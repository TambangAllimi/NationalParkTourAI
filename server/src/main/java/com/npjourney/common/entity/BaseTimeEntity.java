package com.npjourney.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.hibernate.annotations.UpdateTimestamp;

/** created_at + updated_at. DB 의 updated_at 트리거와 함께 동작한다. */
@MappedSuperclass
@Getter
public abstract class BaseTimeEntity extends BaseCreatedEntity {

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
