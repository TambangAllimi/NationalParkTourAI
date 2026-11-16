package com.npjourney.place.client;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.pipeline.client.ExternalJsonClient;
import com.npjourney.place.dto.NaverSearchResponseDto.Status;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class NaverLocalSearchClientTest {
    private final ExternalJsonClient http=mock(ExternalJsonClient.class);
    private final NaverLocalSearchClient client=new NaverLocalSearchClient(http,"test-id","test-secret",true);
    private final ObjectMapper mapper=new ObjectMapper();

    @Test void mapsKoreanNamesAddressesSafeLinksAndScaledCoordinates() throws Exception {
        when(http.get(anyString(),anyMap(),anyMap())).thenReturn(mapper.readTree("""
            {"items":[{"title":"<b>정읍</b> &amp; 식당","category":"음식점>한식","description":"",
            "address":"정읍시 상동","roadAddress":"정읍시 중앙로 1","link":"https://example.com/shop",
            "mapx":"1268600000","mapy":"355700000"}]}
            """));
        var result=client.search(" 정읍 식당 ",5,"random");
        assertThat(result.status()).isEqualTo(Status.AVAILABLE);
        var item=result.items().getFirst();
        assertThat(item.name()).isEqualTo("정읍 & 식당");
        assertThat(item.description()).isNull();
        assertThat(item.lat()).isEqualTo(35.57); assertThat(item.lng()).isEqualTo(126.86);
        assertThat(item.mapAvailable()).isTrue();
        assertThat(item.naverSearchUrl()).contains("search.naver.com").doesNotContain("<b>");
        verify(http).get(contains("naverapihub"),argThat(q->q.get("start").equals("1")&&q.get("query").equals("정읍 식당")),
                argThat(h->h.get("X-NCP-APIGW-API-KEY-ID").equals("test-id")));
    }

    @Test void invalidCoordinatesAndUnsafeLinksDoNotBecomeMarkers() throws Exception {
        when(http.get(anyString(),anyMap(),anyMap())).thenReturn(mapper.readTree("""
            {"items":[{"title":"가게","link":"javascript:alert(1)","mapx":"NaN","mapy":"0"},
            {"title":"다른 가게","mapx":"127.1","mapy":"35.6"}]}
            """));
        var items=client.search("무주",5,"comment").items();
        assertThat(items.getFirst().link()).isNull(); assertThat(items.getFirst().lat()).isNull();
        assertThat(items.getFirst().mapAvailable()).isFalse(); assertThat(items.get(1).mapAvailable()).isTrue();
    }

    @Test void distinguishesEmptyFailureAndMissingCredentials() throws Exception {
        when(http.get(anyString(),anyMap(),anyMap())).thenReturn(mapper.readTree("{\"items\":[]}"));
        assertThat(client.search("정읍",5,"random").status()).isEqualTo(Status.EMPTY);
        when(http.get(anyString(),anyMap(),anyMap())).thenThrow(new IOException("private upstream URL"));
        assertThat(client.search("정읍",5,"random").status()).isEqualTo(Status.UNAVAILABLE);
        assertThat(new NaverLocalSearchClient(http,"","",true).search("정읍",5,"random").status()).isEqualTo(Status.NOT_CONFIGURED);
    }

    @Test void validatesInputsBeforeAnyUpstreamRequest() {
        for(String query:new String[]{"", " ","x".repeat(101),"정읍\n식당"})
            assertThatThrownBy(()->client.search(query,5,"random")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->client.search("정읍",6,"random")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->client.search("정읍",5,"distance")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(http);
    }

    @Test void interruptionPreservesThreadFlag() throws Exception {
        when(http.get(anyString(),anyMap(),anyMap())).thenThrow(new InterruptedException());
        try {
            assertThat(client.search("무주",5,"random").status()).isEqualTo(Status.UNAVAILABLE);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally { Thread.interrupted(); }
    }
}
