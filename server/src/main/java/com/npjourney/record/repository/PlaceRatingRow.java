package com.npjourney.record.repository;

/** 장소별 평점 집계 한 행. placeType 은 DB 값(park_course·local_poi)이다. */
public interface PlaceRatingRow {

    String getPlaceType();

    Long getPlaceRefId();

    Long getRatingSum();

    Long getRatingCount();
}
