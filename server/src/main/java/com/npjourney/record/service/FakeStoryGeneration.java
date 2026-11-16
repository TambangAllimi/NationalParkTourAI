package com.npjourney.record.service;

import com.npjourney.record.dto.VisitLogDto;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** fake 프로필용 {@link StoryGeneration}. 로컬 LLM 없이 방문 기록으로 결정적 문구를 만든다. */
@Component
@Profile("fake")
public class FakeStoryGeneration implements StoryGeneration {

    static final String SAMPLE_NOTE = "\n\n(샘플 여행기 — 로컬 LLM 없이 만든 문구)";
    static final String NO_PLACE_STORY = "오늘의 기록을 바탕으로 쓴 여행기다." + SAMPLE_NOTE;

    @Override
    public String generate(VisitLogDto visitLog) {
        Objects.requireNonNull(visitLog, "visitLog");
        if (visitLog.isEmpty()) {
            throw new IllegalArgumentException("visitLog 가 비어 있습니다.");
        }
        if (visitLog.items().isEmpty()) {
            return NO_PLACE_STORY;
        }
        return visitLog.items().get(0).placeName() + "에서 시작해 " + visitLog.items().size()
                + "곳을 다녀온 하루를 기록했다." + SAMPLE_NOTE;
    }
}
