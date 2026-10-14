package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 편집 재계산의 유일한 계산 함수. 미리보기와 적용이 같은 입력으로 같은 결과를 얻도록 둘 다 이 클래스만 쓴다.
 * 장소 조회·이동시간 포트를 부르므로 트랜잭션 밖에서 호출해야 한다. 이 패키지에는 트랜잭션이 없다.
 */
@Component
public class EditPlanner {

    private final PlaceResolver placeResolver;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine.FixedOrderScheduler scheduler;

    public EditPlanner(PlaceResolver placeResolver, TravelTimeService travelTimeService,
            StayTimePolicy stayTimePolicy) {
        this.placeResolver = placeResolver;
        this.travelTimeService = travelTimeService;
        this.scheduler = new JourneyEngine.FixedOrderScheduler(stayTimePolicy);
    }

    /**
     * 연산을 배열 순서대로 적용하고 첫 변경 위치부터 시각을 다시 배정한다.
     * 완료 접두 구간과 변경 앞 구간은 저장된 시각을 그대로 둔다.
     *
     * @param sessionOrNull 가용 종료 시각·휴식 수준을 읽을 세션, 없으면 null
     */
    public EditPlan plan(JourneyEditBase base, SessionCondition sessionOrNull,
            List<JourneyEditOperationDto> operations) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
