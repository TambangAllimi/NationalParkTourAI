package com.npjourney.journey.entity;

import com.npjourney.common.entity.BaseCreatedEntity;
import com.npjourney.common.enums.EditType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 수정·재계획의 변경 전/후 스냅샷 이력. 선택적 테이블이다.
 * 스냅샷은 JSON 문자열로 보관한다(CSD 의 JsonNode 대신. Jackson 3 와 Hibernate 의 결합을 피하기 위함).
 */
@Entity
@Table(name = "journey_edit_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JourneyEditLog extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long logId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journey_id", nullable = false)
    private Journey journey;

    @Column(name = "edit_type", nullable = false)
    private EditType editType;

    @Column(name = "reason_text")
    private String reasonText;

    @Column(name = "reason_codes")
    private String reasonCodes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_snapshot", columnDefinition = "jsonb")
    private String beforeSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_snapshot", columnDefinition = "jsonb")
    private String afterSnapshot;

    private JourneyEditLog(Journey journey, EditType editType, String reasonText, String reasonCodes,
                           String beforeSnapshot, String afterSnapshot) {
        this.journey = journey;
        this.editType = editType;
        this.reasonText = reasonText;
        this.reasonCodes = reasonCodes;
        this.beforeSnapshot = beforeSnapshot;
        this.afterSnapshot = afterSnapshot;
    }

    public static JourneyEditLog of(Journey journey, EditType editType, String reasonText, String reasonCodes,
                                    String beforeSnapshot, String afterSnapshot) {
        return new JourneyEditLog(journey, editType, reasonText, reasonCodes, beforeSnapshot, afterSnapshot);
    }
}
