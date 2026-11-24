package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PoiCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 일정 후보 부적합 장소 판정. 이름은 실제 local_poi 스냅샷(2026-10-15)에서 가져왔다. Spring 없음. */
@DisplayName("PoiSuitability 일정 후보 부적합 장소 판정")
class PoiSuitabilityTest {

	@ParameterizedTest(name = "상권 허용: {0}")
	@ValueSource(strings = {"샘고을시장", "정읍 연지시장", "무주반딧불시장", "무주전통목공예학교", "반디농특산물판매장",
			"백필먹시곶감", "서울기념품상회", "소원공방", "무주농산물직판장", "성도농원"})
	void keepsTravelRelatedCommercial(String name) {
		assertThat(PoiSuitability.isRecommendable(PoiCategory.COMMERCIAL, name)).isTrue();
	}

	@ParameterizedTest(name = "상권 제외: {0}")
	@ValueSource(strings = {"한결주유소", "큰행복약국", "젠가구", "GS25정읍법원", "씨유정읍역점", "거시기슈퍼", "로엠",
			"정주가스충전소", "무주안경원", "큐이디골프아카데미",
			// 허용 키워드가 있어도 생활 상점이면 뺀다
			"씨유무주장터점", "신시장슈퍼", "로컬희망약국", "정읍원예농협로컬/하나로마트", "시장건강원", "시장철물",
			"풍물장터경매", "정읍시 농산물도매시장", "현수농원조경", "시장닭집,생선"})
	void dropsEverydayStores(String name) {
		assertThat(PoiSuitability.isRecommendable(PoiCategory.COMMERCIAL, name)).isFalse();
	}

	@ParameterizedTest(name = "식음 허용: {0}")
	@ValueSource(strings = {"국화회관", "녹원전통찻집", "천마루", "별미가든", "아름마을순두부",
			// 지점명 "무주점"·"전주점"은 주점이 아니다
			"명륜진사갈비무주점", "교촌치킨무주점", "이삭토스트전북무주점", "두찜전북무주점",
			// "가요"·"바"가 들어가도 유흥업소가 아니다
			"김밥먹으러가요", "활어셀프바"})
	void keepsRestaurants(String name) {
		assertThat(PoiSuitability.isRecommendable(PoiCategory.FOOD, name)).isTrue();
	}

	@ParameterizedTest(name = "식음 제외: {0}")
	@ValueSource(strings = {"뉴W가요주점", "황진이주점", "해후단란주점", "리조트단란주점", "판도라노래", "스타가요광장",
			"연호프", "에티켓호프", "영구네포차", "이자카야심술포차", "생활맥주정읍시기점", "GS25무주점", "세븐일레븐정읍점"})
	void dropsNightlifeAndConvenienceStores(String name) {
		assertThat(PoiSuitability.isRecommendable(PoiCategory.FOOD, name)).isFalse();
	}

	@ParameterizedTest(name = "{0} 은 이름으로 거르지 않는다")
	@EnumSource(value = PoiCategory.class, names = {"SIGHTSEEING", "EXPERIENCE", "LODGING"})
	void otherCategoriesAlwaysPass(PoiCategory category) {
		assertThat(PoiSuitability.isRecommendable(category, "노래하는 주유소 마트")).isTrue();
	}
}
