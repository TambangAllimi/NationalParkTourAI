package com.npjourney.common.embeddable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 장소 데이터 적재 키. (provider, external_id) 로 upsert 한다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalRef {

    public static final String DEFAULT_PROVIDER = "MANUAL";

    @Column(name = "provider", nullable = false)
    private String provider = DEFAULT_PROVIDER;

    @Column(name = "external_id")
    private String externalId;

    public ExternalRef(String provider, String externalId) {
        this.provider = provider == null ? DEFAULT_PROVIDER : provider;
        this.externalId = externalId;
    }
}
