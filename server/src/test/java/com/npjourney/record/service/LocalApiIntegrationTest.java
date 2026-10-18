package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.*;
import com.npjourney.NationalParkTourAiApplication;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Opt-in: owns a uniquely named temporary database; never migrates the working DB. */
@EnabledIfEnvironmentVariable(named = "NPJ_RUN_DB_TESTS", matches = "true")
class LocalApiIntegrationTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private String base;

    @Test void migrationsDiaryOwnershipAndProfileContextWorkThroughHttp() throws Exception {
        Map<String,String> settings = new HashMap<>();
        for (String line : Files.readAllLines(Path.of("..", ".env"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.stripLeading().startsWith("#") || !line.contains("=")) continue;
            int split = line.indexOf('=');
            String value = line.substring(split + 1).strip();
            if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                    || (value.startsWith("'") && value.endsWith("'")))) value = value.substring(1,value.length()-1);
            settings.put(line.substring(0,split).strip(),value);
        }
        String user = settings.getOrDefault("POSTGRES_USER", "npjourney");
        String password = settings.get("POSTGRES_PASSWORD");
        String prefix = "jdbc:postgresql://127.0.0.1:" + settings.getOrDefault("POSTGRES_PORT","5432") + "/";
        String database = "npj_external_verify_" + System.currentTimeMillis();
        if (!database.matches("npj_external_verify_[0-9]{13}")) throw new IllegalStateException("Invalid test database name");
        DriverManager.setLoginTimeout(5);
        boolean created = false;
        ConfigurableApplicationContext context = null;
        try (Connection admin = DriverManager.getConnection(prefix + "postgres", user, password)) {
            try {
                try (Statement sql = admin.createStatement()) { sql.execute("CREATE DATABASE " + database); }
                created = true;
                SpringApplication app = new SpringApplication(NationalParkTourAiApplication.class);
                app.setAdditionalProfiles("fake", "live-weather");
                Map<String,Object> properties = new HashMap<>();
                properties.put("spring.datasource.url", prefix + database);
                properties.put("spring.datasource.username", user);
                properties.put("spring.datasource.password", password);
                properties.put("app.jwt.secret", UUID.randomUUID().toString() + UUID.randomUUID());
                properties.put("server.port", "0");
                properties.put("app.weather.enabled", false);
                properties.put("app.naver.enabled", false);
                properties.put("app.tourapi.enabled", false);
                app.addInitializers(ctx -> ctx.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("isolated-private-test-config", properties)));
                context = app.run();
                int port = ((WebServerApplicationContext) context).getWebServer().getPort();
                base = "http://127.0.0.1:" + port;
                JsonNode owner = json(request("POST", "/api/v1/users/guest", null, null), 201).path("data");
                String token = owner.path("accessToken").asText();
                String userId = owner.path("userId").asText();
                UUID journeyId = UUID.randomUUID();
                try (Connection db = DriverManager.getConnection(prefix + database, user, password)) {
                    try (PreparedStatement sql = db.prepareStatement("INSERT INTO journey(journey_id,user_id,region,title) VALUES (?,?,'내장산','검증 일정')")) {
                        sql.setObject(1,journeyId); sql.setString(2,userId); sql.executeUpdate();
                    }
                    try (Statement sql = db.createStatement(); ResultSet result = sql.executeQuery("SELECT count(*) FROM weather_forecast")) {
                        result.next(); assertThat(result.getLong(1)).isEqualTo(278249);
                    }
                    try (Statement sql = db.createStatement(); ResultSet result = sql.executeQuery("SELECT count(*) FROM flyway_schema_history WHERE success")) {
                        result.next(); assertThat(result.getLong(1)).isEqualTo(9);
                    }
                }
                json(request("PUT", "/api/v1/users/" + userId + "/profile", token,
                        "{\"foodPref\":\"한식\",\"interests\":\"자연\"}"), 200);
                String path = "/api/v1/journeys/" + journeyId + "/story";
                JsonNode saved = json(request("PUT",path + "/diary",token,"{\"diaryContent\":\"직접 쓴 일기\"}"),200).path("data");
                assertThat(saved.path("diaryContent").asText()).isEqualTo("직접 쓴 일기");
                assertThat(saved.path("generatedContent").isNull()).isTrue();
                JsonNode input = json(request("GET",path + "/context",token,null),200).path("data");
                assertThat(input.path("currentProfile").path("foodPref").asText()).isEqualTo("한식");
                assertThat(input.path("completedPlaces").isEmpty()).isTrue();
                assertThat(request("GET",path,null,null).statusCode()).isEqualTo(401);
                String otherToken = json(request("POST","/api/v1/users/guest",null,null),201).path("data").path("accessToken").asText();
                assertThat(request("GET",path,otherToken,null).statusCode()).isEqualTo(403);
                assertThat(request("PUT",path + "/diary",token,mapper.writeValueAsString(Map.of("diaryContent","x".repeat(10001)))).statusCode()).isEqualTo(400);
                assertThat(json(request("GET",path,token,null),200).path("data").path("diaryContent").asText()).isEqualTo("직접 쓴 일기");
                assertThat(request("GET","/api/v1/weather?lat=35.57&lng=126.86",token,null).statusCode()).isEqualTo(200);
                assertThat(request("GET","/api/v1/weather?lat=0&lng=0",token,null).statusCode()).isEqualTo(400);
            } finally {
                if (context != null) context.close();
                if (created) {
                    try (Statement sql = admin.createStatement()) { sql.execute("DROP DATABASE " + database + " WITH (FORCE)"); }
                }
            }
        }
    }

    private HttpResponse<String> request(String method, String path, String token, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type","application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body,StandardCharsets.UTF_8));
        return http.send(request.build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private JsonNode json(HttpResponse<String> response, int status) {
        // Status assertions deliberately omit response bodies (guest responses contain tokens).
        assertThat(response.statusCode()).isEqualTo(status);
        return mapper.readTree(response.body());
    }
}
