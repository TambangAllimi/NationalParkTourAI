package com.npjourney.record.entity;

import com.npjourney.common.entity.BaseCreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 사용자 행동·평가 이벤트(F15). FK 가 모두 SET NULL 이므로 연관관계 없이 값으로만 보관한다.
 * 소유: record 패키지 담당(③). payload 는 JSON 문자열이다.
 */
@Entity
@Table(name = "event_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventLog extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "journey_id")
    private UUID journeyId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb")
    private String payload;

    public static EventLog of(String userId, String sessionId, UUID journeyId, String eventType, String payload) {
        EventLog log = new EventLog();
        log.userId = userId;
        log.sessionId = sessionId;
        log.journeyId = journeyId;
        log.eventType = eventType;
        log.payload = payload;
        return log;
    }
}
