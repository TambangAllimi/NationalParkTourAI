package com.npjourney.place.repository;

import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.pipeline.client.PlaceEnrichmentClient;
import com.npjourney.place.dto.LocalPoiResponseDto;
import com.npjourney.place.dto.MapPlacePageDto;
import com.npjourney.place.service.PlaceQuery;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read-only, parameter-bound DB queries. List pages never call a third-party API. */
@Repository
@RequiredArgsConstructor
public class LocalPoiMapRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public MapPlacePageDto searchForMap(PlaceQuery query) {
        return search(query, null, null, true);
    }

    public MapPlacePageDto search(PlaceQuery query, Double anchorLat, Double anchorLng) {
        return search(query, anchorLat, anchorLng, false);
    }

    private MapPlacePageDto search(PlaceQuery query, Double anchorLat, Double anchorLng,
                                 boolean descriptionsFirst) {
        StringBuilder where = new StringBuilder(" WHERE lat BETWEEN -90 AND 90 AND lng BETWEEN -180 AND 180 AND NOT (lat=0 AND lng=0)");
        Map<String,Object> args = new HashMap<>();
        if (query.region() != null) { where.append(" AND region=:region"); args.put("region",query.region().dbValue()); }
        if (query.category() != null) { where.append(" AND category=:category"); args.put("category",query.category().dbValue()); }
        if (query.query() != null && !query.query().isEmpty()) {
            where.append(" AND (name ILIKE :query ESCAPE '\\' OR address ILIKE :query ESCAPE '\\')");
            args.put("query", "%" + query.query().replace("\\","\\\\").replace("%","\\%").replace("_","\\_") + "%");
        }
        if (query.minLat() != null) {
            where.append(" AND lat BETWEEN :minLat AND :maxLat AND lng BETWEEN :minLng AND :maxLng");
            args.put("minLat",query.minLat()); args.put("maxLat",query.maxLat());
            args.put("minLng",query.minLng()); args.put("maxLng",query.maxLng());
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM local_poi" + where, args, Long.class);
        args.put("size",query.size()); args.put("offset",(long)query.page()*query.size());
        String order = descriptionsFirst
                ? "(NULLIF(BTRIM(description), '') IS NULL) ASC, poi_id ASC"
                : "poi_id ASC";
        if (anchorLat != null && anchorLng != null) {
            args.put("anchorLat",anchorLat); args.put("anchorLng",anchorLng);
            order = "((lat-:anchorLat)*(lat-:anchorLat)+(lng-:anchorLng)*(lng-:anchorLng)*:scale) ASC, poi_id ASC";
            args.put("scale", Math.pow(Math.cos(Math.toRadians(anchorLat)),2));
        }
        var items = jdbc.query("SELECT poi_id, name, region, category, address, lat, lng, business_hours, "
                + "price_level, suitable_for, tags, source, source_url, image_url, description, provider, external_id "
                + "FROM local_poi" + where + " ORDER BY " + order + " LIMIT :size OFFSET :offset", args,
                (rs, row) -> new LocalPoiResponseDto(rs.getLong("poi_id"),rs.getString("name"),
                        db(RegionName.class,rs.getString("region")),db(PoiCategory.class,rs.getString("category")),
                        rs.getString("address"),rs.getObject("lat",Double.class),rs.getObject("lng",Double.class),true,
                        rs.getString("business_hours"),rs.getObject("price_level",Short.class),
                        rs.getString("suitable_for"),rs.getString("tags"),db(DataSource.class,rs.getString("source")),
                        PlaceEnrichmentClient.safeUrl(rs.getString("source_url")),
                        anchorLat == null ? null : distance(anchorLat,anchorLng,rs.getDouble("lat"),rs.getDouble("lng")),
                        PlaceEnrichmentClient.safeUrl(rs.getString("image_url")),rs.getString("description"),
                        rs.getString("provider"),rs.getString("external_id")));
        long count = total == null ? 0 : total;
        return new MapPlacePageDto(items,query.page(),query.size(),count,
                ((long)query.page()+1)*query.size() < count);
    }
    private static <E extends Enum<E> & DbValueEnum> E db(Class<E> type, String value) {
        if (value == null) return null;
        for (E item : type.getEnumConstants()) if (item.dbValue().equals(value)) return item;
        throw new IllegalStateException("Unexpected stored enum in " + type.getSimpleName());
    }
    static int distance(double a, double b, double c, double d) {
        double sinLat=Math.sin(Math.toRadians(c-a)/2), sinLng=Math.sin(Math.toRadians(d-b)/2);
        double h=sinLat*sinLat+Math.cos(Math.toRadians(a))*Math.cos(Math.toRadians(c))*sinLng*sinLng;
        return (int)Math.round(6371000*2*Math.asin(Math.sqrt(Math.min(1,Math.max(0,h)))));
    }
}
