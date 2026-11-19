package com.npjourney.pipeline.search;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.place.entity.NationalParkCourse;

/** 코스·POI 엔티티를 후보 DTO 로 바꾼다. stayMin 은 엔진이 채우므로 null 로 둔다. */
public final class PlaceCandidateMapper {

    private PlaceCandidateMapper() {
    }

    static PlaceCandidateDto fromCourse(NationalParkCourse course, double score) {
        SourceInfo sourceInfo = course.getSourceInfo();
        return new PlaceCandidateDto(PlaceType.PARK_COURSE, course.getCourseId(), course.getCourseName(),
                PlaceCategory.TRAIL, toDto(course.getPoint()), sourceInfo.getSource(), sourceInfo.getSourceUrl(),
                null, course.getDifficulty(), course.getDurationMin(), null, score);
    }

    public static PlaceCandidateDto fromPoi(LocalPoi poi, double score) {
        SourceInfo sourceInfo = poi.getSourceInfo();
        return new PlaceCandidateDto(PlaceType.LOCAL_POI, poi.getPoiId(), poi.getName(),
                PlaceCategory.from(poi.getCategory()), toDto(poi.getPoint()), sourceInfo.getSource(),
                sourceInfo.getSourceUrl(), null, null, null, poi.getTags(), score);
    }

    static GeoPointDto toDto(GeoPoint point) {
        return new GeoPointDto(point.getLat(), point.getLng());
    }
}
