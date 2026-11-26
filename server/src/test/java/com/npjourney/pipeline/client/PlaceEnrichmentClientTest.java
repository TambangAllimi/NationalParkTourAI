package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.place.dto.PoiSnapshot;
import com.npjourney.place.dto.PlaceEnrichmentDto.Status;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PlaceEnrichmentClientTest {
    private final ExternalJsonClient http = mock(ExternalJsonClient.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final PlaceEnrichmentClient client = new PlaceEnrichmentClient(http, "id", "secret", "key", true, true);
    private final PoiSnapshot poi = new PoiSnapshot(1L, "정읍식당", "정읍", PoiCategory.FOOD, "정읍시 중앙로 1",
            35.57,126.86,null,null,"SBIZ","sbiz-1");

    @Test void removesHighlightTagsAndPreservesMissingDescription() throws Exception {
        when(http.get(anyString(), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"items":[{"title":"<b>정읍</b>식당","category":"음식점>한식","description":"",
            "roadAddress":"정읍시 중앙로 1","link":"https://example.com/store"}]}
            """));
        var result = client.naver(poi);
        assertThat(result.status()).isEqualTo(Status.AVAILABLE);
        assertThat(result.description()).isNull();
        assertThat(result.category()).isEqualTo("음식점>한식");
        verify(http).get(contains("naverapihub.apigw.ntruss.com"), anyMap(),
                argThat(headers -> headers.get("X-NCP-APIGW-API-KEY-ID").equals("id")));
    }

    @Test void duplicateNameAtDifferentAddressIsNotAttached() throws Exception {
        when(http.get(anyString(), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"items":[{"title":"정읍식당","roadAddress":"서울 강남구 1","mapx":"1270000000","mapy":"375000000"}]}
            """));
        assertThat(client.naver(poi).status()).isEqualTo(Status.NOT_MATCHED);
    }

    @Test void ambiguousMatchesAreNotSilentlyChosen() throws Exception {
        when(http.get(anyString(), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"items":[{"title":"정읍식당","roadAddress":"정읍시 중앙로 1"},
                      {"title":"정읍식당","roadAddress":"정읍시 중앙로 1"}]}
            """));
        assertThat(client.naver(poi).status()).isEqualTo(Status.AMBIGUOUS);
    }

    @Test void tourDirectIdProvidesMenuAndAttribution() throws Exception {
        var direct = new PoiSnapshot(2L,"정읍식당","정읍",PoiCategory.FOOD,null,null,null,null,null,"TOURAPI","123");
        when(http.get(contains("detailCommon2"), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"response":{"header":{"resultCode":"0000"},"body":{"items":{"item":[{"contenttypeid":"39","overview":"식당 소개"}]}}}}
            """));
        when(http.get(contains("detailIntro2"), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"response":{"header":{"resultCode":"0000"},"body":{"items":{"item":[{"firstmenu":"비빔밥","treatmenu":"비빔밥 / 국밥"}]}}}}
            """));
        when(http.get(contains("detailImage2"), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"response":{"header":{"resultCode":"0000"},"body":{"totalCount":1,"items":{"item":[
                {"originimgurl":"https://example.com/photo.jpg","cpyrhtDivCd":"Type1"}]}}}}
            """));
        var result = client.tour(direct);
        assertThat(result.status()).isEqualTo(Status.AVAILABLE);
        assertThat(result.firstMenu()).isEqualTo("비빔밥");
        assertThat(result.images()).hasSize(1);
        assertThat(result.menuImages()).hasSize(1);
        assertThat(result.images().getFirst().copyrightType()).isEqualTo("Type1");
        verify(http, never()).get(contains("searchKeyword2"), anyMap(), anyMap());
        verify(http, atLeastOnce()).get(contains("detailImage2"),
                argThat(query -> !query.containsKey("subImageYN")), anyMap());
    }

    @Test void missingKeysAndUnsafeImageUrlsAreHandled() {
        var disabled = new PlaceEnrichmentClient(http,"","","",true,true);
        assertThat(disabled.naver(poi).status()).isEqualTo(Status.NOT_CONFIGURED);
        assertThat(disabled.tour(poi).status()).isEqualTo(Status.NOT_CONFIGURED);
        assertThat(PlaceEnrichmentClient.safeUrl("javascript:alert(1)")).isNull();
        verifyNoInteractions(http);
    }
}
