package com.npjourney.theme.dto;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.SlopeType;
import com.npjourney.place.entity.NationalParkCourse;

/** THM-01·02 테마에 묶인 탐방코스 요약(CSD 8.x CourseSummaryResponseDto). 값이 없으면 null 이다. */
public record CourseSummaryResponseDto(
        Long courseId,
        ParkName parkName,
        RegionName region,
        String courseName,
        Difficulty difficulty,
        Float distanceKm,
        Integer durationMin,
        SlopeType slopeType,
        Double lat,
        Double lng,
        DataSource source,
        String sourceUrl) {

    public static CourseSummaryResponseDto from(NationalParkCourse course) {
        GeoPoint point = course.getPoint();
        SourceInfo sourceInfo = course.getSourceInfo();
        return new CourseSummaryResponseDto(
                course.getCourseId(),
                course.getParkName(),
                course.getRegion(),
                course.getCourseName(),
                course.getDifficulty(),
                course.getDistanceKm(),
                course.getDurationMin(),
                course.getSlopeType(),
                point == null ? null : point.getLat(),
                point == null ? null : point.getLng(),
                sourceInfo == null ? null : sourceInfo.getSource(),
                sourceInfo == null ? null : sourceInfo.getSourceUrl());
    }
}
