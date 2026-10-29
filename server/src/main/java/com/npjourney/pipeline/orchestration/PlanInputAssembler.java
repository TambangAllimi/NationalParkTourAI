package com.npjourney.pipeline.orchestration;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.port.GeocodeClient;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 세션 조건과 후보로 일정 창과 PlanInputDto 를 조립한다(출발지 체인·기본값 포함). */
@Component
@RequiredArgsConstructor
public class PlanInputAssembler {

    public static final String INVALID_WINDOW_MESSAGE = "가용 시간의 종료 시각은 시작 시각보다 늦어야 합니다.";

    static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    static final LocalTime DEFAULT_START = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_END = LocalTime.of(18, 0);
    public static final int BASIC_REST_MIN = 15;
    public static final int OFTEN_REST_MIN = 30;

    private static final TransportType DEFAULT_TRANSPORT = TransportType.PRIVATE_CAR;
    private static final WalkLevel DEFAULT_WALK_LEVEL = WalkLevel.NORMAL;
    private static final String DEFAULT_ORIGIN_NAME = "출발지";

    private final Clock clock;
    private final GeocodeClient geocodeClient;
    private final UserProfileRepository userProfileRepository;

    public ScheduleWindow resolveWindow(SessionCondition session) {
        LocalDate date = session.getDate() != null ? session.getDate() : LocalDate.now(clock.withZone(ZONE));
        OffsetDateTime start = toOffset(date, orDefault(session.getAvailableTimeStart(), DEFAULT_START));
        OffsetDateTime end = toOffset(date, orDefault(session.getAvailableTimeEnd(), DEFAULT_END));
        if (!end.isAfter(start)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, INVALID_WINDOW_MESSAGE);
        }
        return new ScheduleWindow(date, start, end);
    }

    public AssembledPlanInput assemble(SessionCondition session, String userId, ScheduleWindow window,
            List<PlaceCandidateDto> candidates) {
        String departureText = departureTextOf(session);
        GeoPointDto origin = resolveOrigin(session, departureText);
        var profile = userProfileRepository.findById(userId).orElse(null);
        TransportType preferredTransport = profile == null || profile.getMobilityPref() == null
                ? DEFAULT_TRANSPORT : profile.getMobilityPref();
        PlanInputDto input = new PlanInputDto(
                candidates,
                origin,
                window.startTime(),
                window.endTime(),
                null,
                restMinOf(session.getRestLevel()),
                session.getTransport() != null ? session.getTransport() : preferredTransport,
                session.getMaxWalkLevel() != null ? session.getMaxWalkLevel() : DEFAULT_WALK_LEVEL,
                profile == null ? null : profile.getStaminaLevel(),
                session.getCompanion(),
                null);
        return new AssembledPlanInput(input, originNameOf(session, departureText));
    }

    private GeoPointDto resolveOrigin(SessionCondition session, String departureText) {
        GeoPointDto sessionPoint = sessionPointOf(session);
        if (sessionPoint != null) {
            return sessionPoint;
        }
        if (departureText == null) {
            return RegionAnchors.pointOf(session.getRegion());
        }
        return geocodeClient.geocode(departureText)
                .map(result -> new GeoPointDto(result.lat(), result.lng()))
                .orElseGet(() -> RegionAnchors.pointOf(session.getRegion()));
    }

    private static String originNameOf(SessionCondition session, String departureText) {
        if (departureText != null) {
            return departureText;
        }
        return sessionPointOf(session) != null ? DEFAULT_ORIGIN_NAME : RegionAnchors.nameOf(session.getRegion());
    }

    /** 세션 출발 좌표. lat·lng 둘 다 있을 때만 "좌표 있음"이고, 아니면 null. */
    private static GeoPointDto sessionPointOf(SessionCondition session) {
        var departure = session.getDeparture();
        if (departure == null || departure.getLat() == null || departure.getLng() == null) {
            return null;
        }
        return new GeoPointDto(departure.getLat(), departure.getLng());
    }

    /** 앞뒤 공백을 제거한 출발지 문자열. 비어 있으면 null. */
    private static String departureTextOf(SessionCondition session) {
        String text = session.getDeparturePoint();
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip();
    }

    private static LocalTime orDefault(LocalTime value, LocalTime fallback) {
        return value != null ? value : fallback;
    }

    private static OffsetDateTime toOffset(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(ZONE).toOffsetDateTime();
    }

    static Integer restMinOf(RestLevel level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case BASIC -> BASIC_REST_MIN;
            case OFTEN -> OFTEN_REST_MIN;
        };
    }
}
