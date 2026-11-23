package com.npjourney.pipeline.search;

import com.npjourney.common.enums.PoiCategory;
import java.util.regex.Pattern;

/**
 * 일정 후보로 부적합한 지역 장소(LOCAL_POI)를 이름으로 거른다. 키워드는 이 클래스에만 둔다.
 * <ul>
 *   <li>상권: 데이터 대부분이 주유소·약국·가구점 같은 생활 상점이라 여행 관련(시장·공예·특산물 등)만 허용하고,
 *       그중에서도 생활 상점(슈퍼·편의점·약국 등)은 뺀다.</li>
 *   <li>식음: 낮 일정·가족 동반에 맞지 않는 유흥·주류 업소와 편의점을 뺀다.</li>
 *   <li>관광·체험·숙박: 이름으로 거르지 않는다.</li>
 * </ul>
 * 라벨(tags·suitable_for)이 채워지기 전까지의 임시 기준이다.
 */
final class PoiSuitability {

    static final Pattern COMMERCIAL_ALLOWED =
            Pattern.compile("시장|장터|공예|공방|특산|토산|기념품|곶감|한과|전통|농원|직판|판매장|로컬푸드");

    static final Pattern EVERYDAY_STORE =
            Pattern.compile("슈퍼|마트|편의점|GS25|씨유|세븐일레븐|이마트24|약국|주유소|충전소|건강원|이불"
                    + "|철물|경매|도매|조경|닭집");

    /** "무주점·전주점·광주점"은 지점 이름이라 주점에서 뺀다. "가요"는 "가요광장"만 본다(예: 김밥먹으러가요). */
    static final Pattern FOOD_EXCLUDED = Pattern.compile(
            "(?<![무전광])주점|단란|유흥|나이트|클럽|노래|가요광장|호프|포차|펍|PUB|이자카야|칵테일|와인바|맥주"
                    + "|편의점|GS25|씨유|세븐일레븐|이마트24");

    private PoiSuitability() {
    }

    static boolean isRecommendable(PoiCategory category, String name) {
        String text = name == null ? "" : name;
        return switch (category) {
            case COMMERCIAL -> COMMERCIAL_ALLOWED.matcher(text).find() && !EVERYDAY_STORE.matcher(text).find();
            case FOOD -> !FOOD_EXCLUDED.matcher(text).find();
            case SIGHTSEEING, EXPERIENCE, LODGING -> true;
        };
    }
}
