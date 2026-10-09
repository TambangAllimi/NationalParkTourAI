package com.npjourney.pipeline.orchestration;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.session.entity.SessionCondition;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** 세션·타임라인으로 소유자 미연결 Journey 와 JourneyItem 을 만드는 순수 계산. */
@Component
public class JourneyAssembler {

    private static final String PARK_SUFFIX = "국립공원";
    private static final String DAY_TRIP_TITLE = "당일여행";
    private static final String ONE_NIGHT_TITLE = "1박2일 여행";

    public Journey assemble(SessionCondition session, ScheduleWindow window, AssembledPlanInput plan,
            TimelineDto timeline) {
        if (timeline.slots().isEmpty()) {
            throw new IllegalStateException("타임라인에 장소 슬롯이 없습니다.");
        }
        ParkName region = Objects.requireNonNull(session.getRegion(), "region");
        PlanInputDto input = plan.input();
        Journey journey = Journey.create(null, null, region, titleOf(region, session.getDurationType()),
                session.getDurationType(), input.transport(), window.date());
        journey.recordDeparture(plan.originName(), toGeoPoint(input.origin()), timeline.departure(),
                timeline.originTravelMin(), timeline.originTravelEstimated(),
                timeline.returnTravelMin(), timeline.returnTravelEstimated());
        journey.markReasonStatus(ReasonStatus.PENDING);
        timeline.slots().forEach(slot -> journey.addItem(toItem(slot)));
        return journey;
    }

    static String titleOf(ParkName region, DurationType durationType) {
        String duration = durationType == DurationType.ONE_NIGHT ? ONE_NIGHT_TITLE : DAY_TRIP_TITLE;
        return region.dbValue() + " " + PARK_SUFFIX + " " + duration;
    }

    private static JourneyItem toItem(TimelineSlotDto slot) {
        JourneyItem item = JourneyItem.create(slot.seqNo(), new PlaceRef(slot.placeType(), slot.placeRefId()),
                slot.placeName(), toGeoPoint(slot.point()), slot.category(),
                new SourceInfo(slot.source(), slot.sourceUrl()), AddedVia.INITIAL);
        item.schedule(slot.arrival(), slot.departure(), slot.stayMin(), slot.travelToNextMin(),
                slot.travelEstimated());
        return item;
    }

    private static GeoPoint toGeoPoint(GeoPointDto point) {
        return new GeoPoint(point.lat(), point.lng());
    }
}
