package com.npjourney.common.embeddable;

import com.npjourney.common.enums.DataSource;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 출처 값 객체(F05·F11). 코스·POI 는 source NOT NULL, journey_item 은 NULL 허용(CSD 미결정 #1). */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SourceInfo {

    @Column(name = "source")
    private DataSource source;

    @Column(name = "source_url")
    private String sourceUrl;

    public SourceInfo(DataSource source, String sourceUrl) {
        this.source = source;
        this.sourceUrl = sourceUrl;
    }
}
