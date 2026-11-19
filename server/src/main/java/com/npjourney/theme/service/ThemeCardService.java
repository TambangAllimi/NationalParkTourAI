package com.npjourney.theme.service;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.theme.dto.CourseSummaryResponseDto;
import com.npjourney.theme.dto.ThemeCardResponseDto;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.entity.ThemeCardCourse;
import com.npjourney.theme.repository.ThemeCardCourseRepository;
import com.npjourney.theme.repository.ThemeCardRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** THM-01·02. 테마 카드와 소속 코스를 읽기만 한다. 데이터를 만들거나 LLM 을 부르지 않는다. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ThemeCardService {

    /** 테마: sort_order 오름차순, 같으면 themeId 오름차순. */
    private static final Comparator<ThemeCard> THEME_ORDER = Comparator
            .comparingInt(ThemeCard::getSortOrder)
            .thenComparing(ThemeCard::getThemeId);

    /** 테마 안 코스: courseId 오름차순(theme_card_course 에 순서 컬럼이 없다). */
    private static final Comparator<CourseSummaryResponseDto> COURSE_ORDER =
            Comparator.comparing(CourseSummaryResponseDto::courseId);

    private final ThemeCardRepository themeCardRepository;
    private final ThemeCardCourseRepository themeCardCourseRepository;

    /** THM-01. region 이 있으면 그 권역 + 권역 무관(NULL) 테마, 없으면 전체. 테마가 없으면 빈 목록. */
    public List<ThemeCardResponseDto> findAll(ParkName region) {
        List<ThemeCard> themes = (region == null
                ? themeCardRepository.findAllByOrderBySortOrderAsc()
                : themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(region))
                .stream().sorted(THEME_ORDER).toList();
        if (themes.isEmpty()) {
            return List.of();
        }
        Map<Long, List<CourseSummaryResponseDto>> coursesByTheme = themeCardCourseRepository
                .findAllWithCourseByThemeIdIn(themes.stream().map(ThemeCard::getThemeId).toList())
                .stream()
                .collect(Collectors.groupingBy(link -> link.getId().getThemeId(),
                        Collectors.mapping(ThemeCardService::toCourse, Collectors.toList())));
        return themes.stream()
                .map(theme -> ThemeCardResponseDto.of(theme,
                        sorted(coursesByTheme.getOrDefault(theme.getThemeId(), List.of()))))
                .toList();
    }

    /** THM-02. 없는 테마는 404 THEME_NOT_FOUND. */
    public ThemeCardResponseDto get(Long themeId) {
        ThemeCard theme = themeCardRepository.findById(themeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THEME_NOT_FOUND));
        List<CourseSummaryResponseDto> courses = themeCardCourseRepository.findAllWithCourseByThemeId(themeId)
                .stream().map(ThemeCardService::toCourse).toList();
        return ThemeCardResponseDto.of(theme, sorted(courses));
    }

    private static CourseSummaryResponseDto toCourse(ThemeCardCourse link) {
        return CourseSummaryResponseDto.from(link.getCourse());
    }

    private static List<CourseSummaryResponseDto> sorted(List<CourseSummaryResponseDto> courses) {
        return courses.stream().sorted(COURSE_ORDER).toList();
    }
}
