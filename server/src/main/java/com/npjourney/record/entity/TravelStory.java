package com.npjourney.record.entity;

import com.npjourney.common.entity.BaseTimeEntity;
import com.npjourney.journey.entity.Journey;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** AI 여행기와 사용자 평가. 소유: record 패키지 담당(③). journey_id UNIQUE 로 Journey 당 1건. */
@Entity
@Table(name = "travel_story")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TravelStory extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "story_id")
    private Long storyId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journey_id", nullable = false, unique = true)
    private Journey journey;

    @Column(name = "content")
    private String content;

    @Column(name = "diary_content")
    private String diaryContent;

    @Column(name = "rating")
    private Short rating;

    @Column(name = "reuse_intent")
    private Boolean reuseIntent;

    public static TravelStory create(Journey journey, String content) {
        TravelStory story = new TravelStory();
        story.journey = journey;
        story.content = content;
        return story;
    }

    public void updateDiary(String diaryContent) { this.diaryContent = diaryContent; }

    public void updateContent(String content) { this.content = content; }

    public void rate(Short rating, Boolean reuseIntent) {
        this.rating = rating;
        this.reuseIntent = reuseIntent;
    }

    /** AI 본문이 있다(STY-01 중복 판정, STY-03 대상). */
    public boolean hasContent() { return content != null; }

    /** 본문·일기가 모두 없는 행은 "여행기 없음"으로 본다(일기를 지워서 남은 빈 행). */
    public boolean isEmpty() { return content == null && diaryContent == null; }

}
