package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.place.entity.NationalParkCourse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 엔티티 → PlaceCandidateDto 매핑(AC-G7). 엔티티 팩토리가 tags·durationMin 을 설정하지 못해 mock 을 쓴다. */
@DisplayName("PlaceCandidateMapper 필드 매핑")
class PlaceCandidateMapperTest {

	private static NationalParkCourse course(String sourceUrl) {
		NationalParkCourse course = mock(NationalParkCourse.class);
		given(course.getCourseId()).willReturn(11L);
		given(course.getCourseName()).willReturn("단풍길");
		given(course.getDifficulty()).willReturn(Difficulty.NORMAL);
		given(course.getDurationMin()).willReturn(90);
		given(course.getPoint()).willReturn(new GeoPoint(35.49, 126.89));
		given(course.getSourceInfo()).willReturn(new SourceInfo(DataSource.PLAN_A_OFFICIAL, sourceUrl));
		return course;
	}

	private static LocalPoi poi(String sourceUrl) {
		LocalPoi poi = mock(LocalPoi.class);
		given(poi.getPoiId()).willReturn(22L);
		given(poi.getName()).willReturn("체험관");
		given(poi.getCategory()).willReturn(PoiCategory.EXPERIENCE);
		given(poi.getTags()).willReturn("  한식 , 카페 ");
		given(poi.getSuitableFor()).willReturn("유아");
		given(poi.getPoint()).willReturn(new GeoPoint(35.50, 126.90));
		given(poi.getSourceInfo()).willReturn(new SourceInfo(DataSource.PLAN_B_TEAM, sourceUrl));
		return poi;
	}

	@Test
	@DisplayName("AC-G7 코스는 PARK_COURSE·TRAIL 로, 난이도·소요시간을 담고 stayMin·tags 는 null 이다")
	void fromCourse() {
		PlaceCandidateDto dto = PlaceCandidateMapper.fromCourse(course("https://example.test/c"), 3.0);

		assertThat(dto).isEqualTo(new PlaceCandidateDto(PlaceType.PARK_COURSE, 11L, "단풍길", PlaceCategory.TRAIL,
				new GeoPointDto(35.49, 126.89), DataSource.PLAN_A_OFFICIAL, "https://example.test/c", null,
				Difficulty.NORMAL, 90, null, 3.0));
	}

	@Test
	@DisplayName("AC-G7 POI 는 LOCAL_POI·카테고리 변환·tags 원문이고 난이도·소요시간·stayMin 은 null 이다")
	void fromPoi() {
		PlaceCandidateDto dto = PlaceCandidateMapper.fromPoi(poi("https://example.test/p"), 2.45);

		assertThat(dto).isEqualTo(new PlaceCandidateDto(PlaceType.LOCAL_POI, 22L, "체험관", PlaceCategory.EXPERIENCE,
				new GeoPointDto(35.50, 126.90), DataSource.PLAN_B_TEAM, "https://example.test/p", null, null, null,
				"  한식 , 카페 ", 2.45));
	}

	@Test
	@DisplayName("AC-G7 sourceUrl 이 null 이면 코스·POI 모두 null 로 매핑한다")
	void nullSourceUrl() {
		assertThat(PlaceCandidateMapper.fromCourse(course(null), 3.0).sourceUrl()).isNull();
		assertThat(PlaceCandidateMapper.fromPoi(poi(null), 2.0).sourceUrl()).isNull();
	}
}
