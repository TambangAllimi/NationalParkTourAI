package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.*;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.place.dto.PlaceEnrichmentDto.Status;
import com.npjourney.place.dto.PoiSnapshot;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.ObjectMapper;

/** Opt-in only: a few real requests. Private keys are never included in reports/logs. */
@EnabledIfEnvironmentVariable(named = "NPJ_RUN_LIVE_API_TESTS", matches = "true")
class LiveApiSmokeTest {
    private Properties keys() throws Exception {
        Properties result = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(System.getProperty("user.home"), ".npjourney", "api-keys.properties"), StandardCharsets.UTF_8)) {
            result.load(reader);
        }
        return result;
    }

    private PlaceEnrichmentClient places(Properties keys) {
        ExternalJsonClient transport = new ExternalJsonClient(new ObjectMapper()) {
            @Override public tools.jackson.databind.JsonNode get(String endpoint, java.util.Map<String,String> query,
                    java.util.Map<String,String> headers) throws java.io.IOException, InterruptedException {
                var result = super.get(endpoint, query, headers);
                // Diagnostic metadata only: never print credentials, request URL or response body.
                System.out.printf("api-operation=%s result-code=%s total-count=%s%n",
                        endpoint.substring(endpoint.lastIndexOf('/') + 1),
                        result.path("response").path("header").path("resultCode").asText("n/a"),
                        result.path("response").path("body").path("totalCount").asText("n/a"));
                if (!result.has("response") && result.has("resultCode")) {
                    System.out.printf("api-response-type=%s%n", result.getNodeType());
                    if (result.isObject()) {
                        java.util.Map<?,?> shape = new ObjectMapper().convertValue(result, java.util.Map.class);
                        System.out.println("api-root-field-names=" + shape.keySet());
                        for (var entry : shape.entrySet()) {
                            if (entry.getValue() instanceof java.util.Map<?,?> nested)
                                System.out.println("api-nested-field-names=" + entry.getKey() + ":" + nested.keySet());
                        }
                    }
                    var gateway = result.path("OpenAPI_ServiceResponse").path("cmmMsgHeader");
                    System.out.printf("api-gateway reason-code=%s error-name=%s flat-code=%s%n",
                            gateway.path("returnReasonCode").asText("n/a"), gateway.path("errMsg").asText("n/a"),
                            result.path("resultCode").asText("n/a"));
                    String message = result.path("resultMsg").asText("");
                    String credential = query.get("serviceKey");
                    if (credential != null && !credential.isEmpty()) message = message.replace(credential, "[REDACTED]");
                    if (!message.isEmpty()) System.out.println("api-service-message=" + message);
                }
                return result;
            }
        };
        return new PlaceEnrichmentClient(transport,
                keys.getProperty("app.naver.client-id", ""), keys.getProperty("app.naver.client-secret", ""),
                keys.getProperty("app.tourapi.api-key", ""), true, true);
    }

    @Test void kmaLatestForecastWorksWithPortalKey() throws Exception {
        var client = new KmaWeatherClient(new ExternalJsonClient(new ObjectMapper()), Clock.systemUTC(),
                keys().getProperty("app.weather.api-key", ""), true);
        assertThat(client.forecast(35.57, 126.86)).isPresent();
    }

    @Test void naverApiHubCredentialsWork() throws Exception {
        var poi = new PoiSnapshot(1L,"산아래","정읍",PoiCategory.FOOD,"전북특별자치도 정읍시 삼바실길 9",
                null,null,null,null,"MANUAL",null);
        var result = places(keys()).naver(poi);
        assertThat(result.status()).isNotIn(Status.UNAVAILABLE, Status.NOT_CONFIGURED);
    }

    @Test void tourDetailsAndImageOperationsWorkForExistingTourApiRecord() throws Exception {
        // ID 135563 is from the committed TOURAPI snapshot (poi_id=4784).
        var poi = new PoiSnapshot(4784L,"기존 관광정보 장소","무주",PoiCategory.FOOD,null,
                null,null,null,null,"TOURAPI","135563");
        var result = places(keys()).tour(poi);
        assertThat(result.status()).isEqualTo(Status.AVAILABLE);
        assertThat(result.introStatus()).isEqualTo(Status.AVAILABLE);
        assertThat(result.imageStatus()).isNotEqualTo(Status.UNAVAILABLE);
        assertThat(result.menuImageStatus()).isNotEqualTo(Status.UNAVAILABLE);
    }
}
