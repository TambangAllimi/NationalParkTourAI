package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.port.ReasonGeneration;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 슬롯마다 고정 문구를 돌려주는 Fake. candidates 는 무시한다. */
@Profile("fake")
@Component
public class FakeReasonGeneration implements ReasonGeneration {

    private static final String REASON_SUFFIX = " — 선택하신 조건에 맞춰 추천한 장소예요. (샘플 문구)";

    @Override
    public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(candidates, "candidates");
        return timeline.slots().stream().map(FakeReasonGeneration::toReason).toList();
    }

    private static ReasonResultDto toReason(TimelineSlotDto slot) {
        return new ReasonResultDto(slot.seqNo(), slot.placeName() + REASON_SUFFIX);
    }
}
