package com.npjourney.theme.entity;

import com.npjourney.common.entity.BaseCreatedEntity;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 목적지 미정 사용자를 위한 테마 카드(F03). intro_story 는 사전 작성 문구이며 런타임 LLM 호출 대상이 아니다. */
@Entity
@Table(name = "theme_card")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ThemeCard extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "theme_id")
    private Long themeId;

    @Column(name = "theme_name", nullable = false)
    private String themeName;

    @Column(name = "region")
    private ParkName region;

    @Column(name = "intro_story")
    private String introStory;

    @Column(name = "mini_timeline")
    private String miniTimeline;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "title_emoji")
    private String titleEmoji;

    /** D-1 카드의 한 줄 설명. D-1a 상세 스토리는 introStory. */
    @Column(name = "summary")
    private String summary;

    /** 카드 칩 태그. 콤마 구분. */
    @Column(name = "tags")
    private String tags;

    @Column(name = "estimated_duration_label")
    private String estimatedDurationLabel;

    @Column(name = "difficulty_label")
    private Difficulty difficultyLabel;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @OneToMany(mappedBy = "themeCard")
    @OrderBy("seqNo ASC")
    private List<ThemeCardItem> items = new ArrayList<>();

    private ThemeCard(String themeName, ParkName region, String introStory, String miniTimeline,
                      String imageUrl, int sortOrder) {
        this.themeName = themeName;
        this.region = region;
        this.introStory = introStory;
        this.miniTimeline = miniTimeline;
        this.imageUrl = imageUrl;
        this.sortOrder = sortOrder;
    }

    public static ThemeCard create(String themeName, ParkName region, String introStory,
                                   String miniTimeline, String imageUrl, int sortOrder) {
        return new ThemeCard(themeName, region, introStory, miniTimeline, imageUrl, sortOrder);
    }
}
