package com.npjourney.place.controller;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.place.client.NaverLocalSearchClient;
import com.npjourney.place.dto.*;
import com.npjourney.place.service.PlaceReadService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PlaceController.class)
@Import({SecurityConfig.class,GlobalExceptionHandler.class})
class PlaceControllerWebMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean PlaceReadService places;
    @MockitoBean NaverLocalSearchClient naver;
    private final String token=JwtTestSupport.bearer(JwtTestSupport.validToken("place-test-user",true));

    @Test void searchMapAndPrivateNearbyRequireAuthentication() throws Exception {
        mvc.perform(get("/api/v1/places/search").param("query","정읍")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/places/map").param("region","JEONGEUP")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/places/local").param("journeyId","00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(places,naver);
    }
    @Test void authenticatedSearchUsesCommonEnvelope() throws Exception {
        when(naver.search("정읍",5,"random")).thenReturn(new NaverSearchResponseDto(NaverSearchResponseDto.Status.EMPTY,"정읍",List.of()));
        mvc.perform(get("/api/v1/places/search").param("query","정읍").header("Authorization",token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("EMPTY"));
    }
    @Test void invalidMapBoundsAndUnknownEnumsReturn400() throws Exception {
        mvc.perform(get("/api/v1/places/map").param("minLat","NaN").param("minLng","126")
                .param("maxLat","36").param("maxLng","127").header("Authorization",token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/places/map").param("region","unknown").header("Authorization",token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/places/map").param("region","JEONGEUP").param("size","201").header("Authorization",token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/places/UNKNOWN/1")).andExpect(status().isBadRequest());
        verifyNoInteractions(places);
    }
    @Test void detailUsesExistingPublicPolicyAndMapPaginationIsExplicit() throws Exception {
        when(places.detail(any(),eq(1L))).thenReturn(null);
        mvc.perform(get("/api/v1/places/LOCAL_POI/1")).andExpect(status().isOk());
        when(places.map(any())).thenReturn(new MapPlacePageDto(List.of(),0,100,0,false));
        mvc.perform(get("/api/v1/places/map").param("region","JEONGEUP").header("Authorization",token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hasNext").value(false));
    }
}
