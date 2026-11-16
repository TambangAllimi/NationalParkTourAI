package com.npjourney.session.repository;

import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionConditionRepository extends JpaRepository<SessionCondition, String> {

    List<SessionCondition> findByUser_UserIdOrderByCreatedAtDesc(String userId);

    /** USR-04: 본인 소유 최신 세션 1건. */
    Optional<SessionCondition> findFirstByUser_UserIdOrderByCreatedAtDesc(String userId);
}
