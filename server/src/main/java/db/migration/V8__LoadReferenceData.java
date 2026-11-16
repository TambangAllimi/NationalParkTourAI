package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.postgresql.PGConnection;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;

/** Immutable snapshot of the seven reference tables, exported on 2026-10-15.
 * Existing records must match exactly; conflicting databases are never overwritten.
 * Flyway owns the transaction. Do not commit or close its connection here.
 */
public class V8__LoadReferenceData extends BaseJavaMigration {
    private static final String ROOT = "/db/data/reference_20261015/";
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z][a-z0-9_]*");
    // Referenced records are inserted before referencing records.
    private static final String[][] TABLES = {
        {"local_poi", "poi_id"},
        {"national_park_course", "course_id"},
        {"national_park_boundary", "boundary_id"},
        {"national_park_trail", "trail_id"},
        {"national_park_facility", "facility_id"},
        {"national_park_risk_area", "risk_area_id"},
        {"weather_forecast", "weather_forecast_id"}
    };

    private static InputStream resource(String name) throws IOException {
        InputStream stream = V8__LoadReferenceData.class.getResourceAsStream(ROOT + name);
        if (stream == null) throw new IOException("Missing seed resource: " + ROOT + name);
        return stream;
    }

    @Override
    public Integer getChecksum() {
        // Stable across machines/JDK builds; checksums of the data are in this manifest.
        try (InputStream in = resource("manifest.properties")) {
            CRC32 crc = new CRC32();
            crc.update(in.readAllBytes());
            return (int) crc.getValue();
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read reference-data manifest", ex);
        }
    }

    @Override
    public void migrate(Context context) throws Exception {
        Properties manifest = new Properties();
        try (InputStream in = resource("manifest.properties")) {
            manifest.load(in);
        }
        Connection connection = context.getConnection();
        if (connection.getAutoCommit()) {
            throw new SQLException("Reference-data migration requires a Flyway transaction");
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET LOCAL TIME ZONE 'Asia/Seoul'");
            statement.execute("SET LOCAL DateStyle = 'ISO, YMD'");
        }
        for (String[] table : TABLES) {
            load(connection, manifest, table[0], table[1]);
        }
        // Explicit snapshot IDs must never cause future generated-ID collisions.
        // Preserve an already-higher sequence. PostgreSQL sequence changes are not rolled back.
        for (String[] table : TABLES) {
            advanceSequence(connection, table[0], table[1]);
        }
    }

    private static String quoted(String name) {
        if (!IDENTIFIER.matcher(name).matches()) {
            throw new IllegalArgumentException("Unexpected identifier: " + name);
        }
        return "\"" + name + "\"";
    }

    private static String columns(String[] names, String alias) {
        StringBuilder result = new StringBuilder();
        for (String name : names) {
            if (!result.isEmpty()) result.append(',');
            result.append(alias).append(quoted(name));
        }
        return result.toString();
    }

    private static void load(Connection connection, Properties manifest,
                             String table, String id) throws Exception {
        long expected = Long.parseLong(manifest.getProperty(table + ".rows"));
        String expectedHeader = manifest.getProperty(table + ".columns");
        String expectedHash = manifest.getProperty(table + ".sha256");
        String[] names = expectedHeader.split(",");
        String cols = columns(names, "");
        String target = "public." + quoted(table);
        String temp = quoted("seed_v8_" + table);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TEMP TABLE " + temp + " (LIKE " + target + ") ON COMMIT DROP");
        }
        long copied;
        try (DigestInputStream raw = new DigestInputStream(resource(table + ".csv.gz"), digest);
             GZIPInputStream gzip = new GZIPInputStream(raw);
             BufferedReader reader = new BufferedReader(new InputStreamReader(gzip, StandardCharsets.UTF_8))) {
            if (!expectedHeader.equals(reader.readLine())) {
                throw new IOException("Seed CSV header mismatch: " + table);
            }
            // PostgreSQL COPY parses CSV, including multiline quoted fields and SQL NULLs.
            copied = connection.unwrap(PGConnection.class).getCopyAPI().copyIn(
                "COPY " + temp + " (" + cols + ") FROM STDIN WITH (FORMAT csv)", reader);
            // Drain any remaining compressed bytes for the whole-file hash.
            while (raw.read() != -1) { }
        }
        String hash = HexFormat.of().formatHex(digest.digest());
        if (copied != expected || !hash.equals(expectedHash)) {
            throw new IOException("Seed integrity check failed for " + table
                + ": expected " + expected + " rows, copied " + copied);
        }
        try (Statement statement = connection.createStatement()) {
            // Missing IDs may be inserted. A natural-key/ID conflict is checked below.
            int inserted = statement.executeUpdate("INSERT INTO " + target + " (" + cols
                + ") OVERRIDING SYSTEM VALUE SELECT " + cols + " FROM " + temp
                + " ON CONFLICT DO NOTHING");
            String verify = "SELECT count(*) FROM " + temp + " s LEFT JOIN " + target
                + " t ON t." + quoted(id) + " = s." + quoted(id)
                + " WHERE t." + quoted(id) + " IS NULL OR ROW(" + columns(names, "t.")
                + ") IS DISTINCT FROM ROW(" + columns(names, "s.") + ")";
            try (ResultSet result = statement.executeQuery(verify)) {
                result.next();
                if (result.getLong(1) != 0) {
                    throw new SQLException("Existing reference data conflicts with snapshot in " + table
                        + ". No rows will be overwritten. Use a separate empty test database or reconcile explicitly.");
                }
            }
            statement.execute("DROP TABLE " + temp);
            System.out.printf("[reference-seed] %s: verified=%d, inserted=%d%n", table, copied, inserted);
        }
    }

    private static void advanceSequence(Connection connection, String table, String id) throws SQLException {
        String sequence;
        try (PreparedStatement query = connection.prepareStatement("SELECT pg_get_serial_sequence(?, ?)")) {
            query.setString(1, "public." + table);
            query.setString(2, id);
            try (ResultSet result = query.executeQuery()) {
                result.next();
                sequence = result.getString(1);
            }
        }
        if (sequence == null) throw new SQLException("Missing ID sequence for " + table);
        long maximum;
        try (Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT COALESCE(max(" + quoted(id) + "),1) FROM public." + quoted(table))) {
            result.next();
            maximum = result.getLong(1);
        }
        // Name comes exclusively from PostgreSQL's catalog, not from the CSV.
        try (Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT last_value FROM " + sequence)) {
            result.next();
            maximum = Math.max(maximum, result.getLong(1));
        }
        try (PreparedStatement query = connection.prepareStatement("SELECT setval(?::regclass, ?, true)")) {
            query.setString(1, sequence);
            query.setLong(2, maximum);
            query.execute();
        }
    }
}
