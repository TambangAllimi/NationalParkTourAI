package com.npjourney.pipeline.rating;

/**
 * 여행기 평점을 장소 가중치로 바꾸는 규칙(AT-12, 보정 평균). 평점이 적을 때 한두 건에 크게 흔들리지 않도록
 * 중립 평점(3점) 3건을 미리 섞어 평균을 낸 뒤 3으로 나눈다. 이력이 없으면 1.0(중립)이다.
 */
public final class RatingWeightPolicy {

    public static final double NEUTRAL_WEIGHT = 1.0;
    static final double PRIOR_MEAN = 3.0;
    static final int PRIOR_COUNT = 3;
    static final double NEUTRAL_RATING = 3.0;

    private RatingWeightPolicy() {
    }

    public static double weightOf(long ratingSum, long ratingCount) {
        if (ratingCount <= 0) {
            return NEUTRAL_WEIGHT;
        }
        double adjustedMean = (ratingSum + PRIOR_MEAN * PRIOR_COUNT) / (ratingCount + PRIOR_COUNT);
        return adjustedMean / NEUTRAL_RATING;
    }
}
