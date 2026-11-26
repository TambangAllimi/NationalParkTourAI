package com.npjourney.pipeline.client;

import com.npjourney.common.enums.PoiCategory;
import com.npjourney.place.dto.PlaceEnrichmentDto.Media;
import com.npjourney.place.dto.PlaceEnrichmentDto.NaverPlace;
import com.npjourney.place.dto.PlaceEnrichmentDto.Status;
import com.npjourney.place.dto.PlaceEnrichmentDto.TourDetails;
import com.npjourney.place.dto.PoiSnapshot;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;

/** Naver API Hub supplies metadata, TourAPI supplies licensed photos/menu where available.
 * Only unambiguous name + address/coordinate matches can enrich an existing place.
 */
@Slf4j
@Component
public class PlaceEnrichmentClient {
    private static final String TOUR = "https://apis.data.go.kr/B551011/KorService2/";
    private final ExternalJsonClient http;
    private final String naverId;
    private final String naverSecret;
    private final String tourKey;
    private final boolean naverEnabled;
    private final boolean tourEnabled;

    public PlaceEnrichmentClient(ExternalJsonClient http,
            @Value("${app.naver.client-id:}") String naverId,
            @Value("${app.naver.client-secret:}") String naverSecret,
            @Value("${app.tourapi.api-key:}") String tourKey,
            @Value("${app.naver.enabled:false}") boolean naverEnabled,
            @Value("${app.tourapi.enabled:false}") boolean tourEnabled) {
        this.http = http; this.naverId = naverId; this.naverSecret = naverSecret;
        this.tourKey = tourKey; this.naverEnabled = naverEnabled; this.tourEnabled = tourEnabled;
    }

    public NaverPlace naver(PoiSnapshot poi) {
        if (!naverEnabled || naverId.isBlank() || naverSecret.isBlank()) return absentNaver(Status.NOT_CONFIGURED);
        try {
            JsonNode root = http.get("https://naverapihub.apigw.ntruss.com/search/v1/local",
                    Map.of("query", poi.region() + " " + poi.name(), "display", "5", "start", "1", "format", "json"),
                    Map.of("X-NCP-APIGW-API-KEY-ID", naverId, "X-NCP-APIGW-API-KEY", naverSecret));
            if (root.has("error") || root.has("errorCode") || !root.path("items").isArray()) return absentNaver(Status.UNAVAILABLE);
            List<JsonNode> matches = new ArrayList<>();
            for (JsonNode item : root.path("items")) {
                if (samePlace(poi, text(item, "title"), text(item, "address"),
                        text(item, "roadAddress"), coordinate(item, "mapy", true), coordinate(item, "mapx", true))) matches.add(item);
            }
            if (matches.size() > 1) return absentNaver(Status.AMBIGUOUS);
            if (matches.isEmpty()) return absentNaver(root.path("items").isEmpty() ? Status.EMPTY : Status.NOT_MATCHED);
            JsonNode item = matches.getFirst();
            // Description may legitimately be empty; link is not necessarily a Naver Maps URL.
            return new NaverPlace(Status.AVAILABLE, text(item, "category"), text(item, "description"), safeUrl(text(item, "link")));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return absentNaver(Status.UNAVAILABLE);
        } catch (Exception failure) {
            log.warn("place.naver.unavailable cause={}", failure.getClass().getSimpleName());
            return absentNaver(Status.UNAVAILABLE);
        }
    }

    public TourDetails tour(PoiSnapshot poi) {
        if (!tourEnabled || tourKey.isBlank()) return TourDetails.absent(Status.NOT_CONFIGURED);
        try {
            String id = "TOURAPI".equals(poi.provider()) && poi.externalId() != null
                    && poi.externalId().matches("[0-9]+") ? poi.externalId() : null;
            if (id == null) {
                List<JsonNode> matches = new ArrayList<>();
                for (JsonNode item : items(call("searchKeyword2", Map.of("keyword", poi.name(), "numOfRows", "20", "pageNo", "1")))) {
                    if (compatible(poi.category(), text(item, "contenttypeid"))
                            && samePlace(poi, text(item, "title"), address(item), null,
                                    coordinate(item, "mapy", false), coordinate(item, "mapx", false))) matches.add(item);
                }
                if (matches.size() > 1) return TourDetails.absent(Status.AMBIGUOUS);
                if (matches.isEmpty()) return TourDetails.absent(Status.NOT_MATCHED);
                id = text(matches.getFirst(), "contentid");
            }
            if (id == null || !id.matches("[0-9]+")) return TourDetails.absent(Status.NOT_MATCHED);
            List<JsonNode> common = items(call("detailCommon2", Map.of("contentId", id)));
            if (common.isEmpty()) return TourDetails.absent(Status.EMPTY);
            JsonNode detail = common.getFirst();
            String type = text(detail, "contenttypeid");
            String description = text(detail, "overview");
            Map<String, Media> photos = new LinkedHashMap<>();
            add(photos, text(detail, "firstimage"), text(detail, "title"), text(detail, "cpyrhtDivCd"));
            JsonNode introduction = null;
            Status introStatus;
            try {
                introduction = items(call("detailIntro2", Map.of("contentId", id,
                        "contentTypeId", type == null ? typeOf(poi.category()) : type))).stream().findFirst().orElse(null);
                introStatus = introduction == null ? Status.EMPTY : Status.AVAILABLE;
            } catch (InterruptedException interrupted) { throw interrupted; }
            catch (Exception unavailable) { introStatus = Status.UNAVAILABLE; }
            ImagePage gallery = images(id, "Y");
            gallery.images().forEach(image -> photos.putIfAbsent(image.url(), image));
            ImagePage menu = poi.category() == PoiCategory.FOOD ? images(id, "N") : new ImagePage(List.of(), false, Status.EMPTY);
            return new TourDetails(Status.AVAILABLE, id, description,
                    introduction == null ? null : text(introduction, "firstmenu"),
                    introduction == null ? null : text(introduction, "treatmenu"),
                    List.copyOf(photos.values()), menu.images(), gallery.truncated() || menu.truncated(),
                    introStatus, gallery.status(), menu.status());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return TourDetails.absent(Status.UNAVAILABLE);
        } catch (Exception failure) {
            log.warn("place.tourapi.unavailable cause={}", failure.getClass().getSimpleName());
            return TourDetails.absent(Status.UNAVAILABLE);
        }
    }

    private JsonNode call(String operation, Map<String, String> args) throws Exception {
        Map<String, String> query = new LinkedHashMap<>(args);
        query.put("serviceKey", tourKey);
        query.put("MobileOS", "ETC"); query.put("MobileApp", "NationalParkTourAI"); query.put("_type", "json");
        JsonNode response = http.get(TOUR + operation, query, Map.of()).path("response");
        String code = response.path("header").path("resultCode").asText();
        if (!code.equals("0000") && !code.equals("00")) throw new IllegalStateException("TourAPI service unavailable");
        return response.path("body");
    }

    private record ImagePage(List<Media> images, boolean truncated, Status status) { }

    private ImagePage images(String id, String kind) throws InterruptedException {
        // Bound latency and quota use: at most 50 images per kind; report truncation explicitly.
        try {
            JsonNode body = call("detailImage2", Map.of("contentId", id, "imageYN", kind,
                    "numOfRows", "50", "pageNo", "1"));
            Map<String, Media> images = new LinkedHashMap<>();
            for (JsonNode item : items(body)) add(images, text(item, "originimgurl"), text(item, "imgname"), text(item, "cpyrhtDivCd"));
            return new ImagePage(List.copyOf(images.values()), body.path("totalCount").asInt(0) > 50,
                    images.isEmpty() ? Status.EMPTY : Status.AVAILABLE);
        } catch (InterruptedException interrupted) { throw interrupted; }
        catch (Exception unavailable) { return new ImagePage(List.of(), false, Status.UNAVAILABLE); }
    }

    private static void add(Map<String, Media> images, String url, String caption, String license) {
        String safe = safeUrl(url);
        if (safe != null) images.putIfAbsent(safe, new Media(safe, caption, license, "한국관광공사 TourAPI", "TOURAPI"));
    }

    private static List<JsonNode> items(JsonNode body) {
        JsonNode node = body.path("items").path("item");
        List<JsonNode> result = new ArrayList<>();
        if (node.isArray()) node.forEach(result::add);
        else if (node.isObject()) result.add(node);
        return result;
    }

    private static NaverPlace absentNaver(Status status) { return new NaverPlace(status, null, null, null); }

    static boolean samePlace(PoiSnapshot poi, String name, String address, String roadAddress, Double lat, Double lng) {
        if (name == null || !normalized(poi.name()).equals(normalized(name))) return false;
        String expected = normalized(poi.address());
        boolean sameAddress = !expected.isEmpty()
                && (expected.equals(normalized(address)) || expected.equals(normalized(roadAddress)));
        if (sameAddress) return true;
        if (poi.lat() == null || poi.lng() == null || lat == null || lng == null
                || !Double.isFinite(lat) || !Double.isFinite(lng) || lat < -90 || lat > 90 || lng < -180 || lng > 180) return false;
        double dLat = Math.toRadians(lat - poi.lat());
        double dLng = Math.toRadians(lng - poi.lng());
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(poi.lat())) * Math.cos(Math.toRadians(lat)) * Math.pow(Math.sin(dLng / 2), 2);
        double meters = 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a)));
        return meters <= 200;
    }

    private static Double coordinate(JsonNode node, String key, boolean naver) {
        String value = text(node, key);
        if (value == null) return null;
        try {
            double number = Double.parseDouble(value);
            return naver && Math.abs(number) > 180 ? number / 10_000_000 : number;
        } catch (NumberFormatException invalid) { return null; }
    }

    private static String normalized(String value) {
        return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String address(JsonNode item) {
        String a = text(item, "addr1"), b = text(item, "addr2");
        return (a == null ? "" : a) + (b == null ? "" : " " + b);
    }

    private static String text(JsonNode node, String key) {
        String value = node.path(key).asText("");
        value = HtmlUtils.htmlUnescape(value).replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]*>", "").strip();
        return value.isEmpty() ? null : value;
    }

    public static String safeUrl(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            URI parsed = URI.create(url);
            return ("https".equalsIgnoreCase(parsed.getScheme()) || "http".equalsIgnoreCase(parsed.getScheme()))
                    && parsed.getHost() != null && parsed.getUserInfo() == null ? url : null;
        } catch (IllegalArgumentException invalid) { return null; }
    }

    private static boolean compatible(PoiCategory category, String type) {
        if (category == PoiCategory.SIGHTSEEING) return Set.of("12", "14", "15").contains(type == null ? "" : type);
        return typeOf(category).equals(type);
    }

    private static String typeOf(PoiCategory category) {
        return switch (category) { case FOOD -> "39"; case LODGING -> "32"; case COMMERCIAL -> "38";
            case EXPERIENCE -> "28"; case SIGHTSEEING -> "12"; };
    }
}
