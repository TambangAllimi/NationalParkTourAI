package com.npjourney.place.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.*;
import com.npjourney.common.exception.*;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.place.dto.MapPlacePageDto;
import com.npjourney.place.entity.NationalParkCourse;
import com.npjourney.place.repository.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PlaceReadServiceTest {
    private final LocalPoiMapRepository map=mock(LocalPoiMapRepository.class);
    private final LocalPoiRepository pois=mock(LocalPoiRepository.class);
    private final NationalParkCourseRepository courses=mock(NationalParkCourseRepository.class);
    private final JourneyRepository journeys=mock(JourneyRepository.class);
    private final CurrentUserProvider users=mock(CurrentUserProvider.class);
    private final PlaceReadService service=new PlaceReadService(map,pois,courses,journeys,users);

    @Test void validatesBoundsPaginationCategoryAndRegionAliases() {
        assertThat(PlaceQuery.region("NAEJANGSAN")).isEqualTo(RegionName.JEONGEUP);
        assertThat(PlaceQuery.category("숙박")).isEqualTo(PoiCategory.LODGING);
        assertThatThrownBy(()->new PlaceQuery(null,null,null,null,null,null,null,0,100)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->new PlaceQuery(RegionName.MUJU,null,null,35d,null,null,null,0,100)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->new PlaceQuery(null,null,null,36d,127d,35d,128d,0,100)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->new PlaceQuery(null,null,null,Double.NaN,127d,36d,128d,0,100)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->new PlaceQuery(RegionName.MUJU,null,null,null,null,null,null,0,201)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->PlaceQuery.category("UNKNOWN")).isInstanceOf(BusinessException.class);
    }

    @Test void privateJourneyIsRejectedBeforeMapRead() {
        UUID id=UUID.randomUUID(); Journey journey=mock(Journey.class);
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.of(journey));
        doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(users).assertOwner(null);
        assertThatThrownBy(()->service.nearby(id,null,0,100)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(map);
    }

    @Test void missingJourneyHas404AndMissingAnchorHasNoInventedLocation() {
        UUID id=UUID.randomUUID();
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.empty());
        assertThatThrownBy(()->service.nearby(id,null,0,100)).isInstanceOf(BusinessException.class);
        Journey journey=mock(Journey.class);
        when(journey.getItems()).thenReturn(List.of());
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.of(journey));
        assertThat(service.nearby(id,null,0,100)).isEmpty();
        verifyNoInteractions(map);
    }

    @Test void nearbyUsesFirstCourseSnapshotAndJourneyRegion() {
        UUID id=UUID.randomUUID(); Journey journey=mock(Journey.class); JourneyItem item=mock(JourneyItem.class);
        when(journey.getItems()).thenReturn(List.of(item)); when(journey.getRegion()).thenReturn(ParkName.DEOGYUSAN);
        when(item.getCategory()).thenReturn(PlaceCategory.TRAIL); when(item.getPoint()).thenReturn(new GeoPoint(35.8,127.7));
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.of(journey));
        when(map.search(any(),anyDouble(),anyDouble())).thenReturn(new MapPlacePageDto(List.of(),0,100,0,false));
        service.nearby(id,"FOOD",0,100);
        verify(map).search(argThat(q->q.region()==RegionName.MUJU&&q.category()==PoiCategory.FOOD
                &&q.minLat()<35.8&&q.maxLat()>35.8),eq(35.8),eq(127.7));
    }

    @Test void courseWithoutCoordinatesStillHasDetailButCannotBeMapped() {
        var course=NationalParkCourse.create(ParkName.NAEJANGSAN,null,"검증 코스",Difficulty.EASY,null,null);
        when(courses.findById(1L)).thenReturn(Optional.of(course));
        var detail=service.detail(PlaceType.PARK_COURSE,1L);
        assertThat(detail.name()).isEqualTo("검증 코스"); assertThat(detail.lat()).isNull();
        assertThat(detail.region()).isNull(); assertThat(detail.description()).isNull();
        assertThat(detail.mapAvailable()).isFalse();
    }
}
