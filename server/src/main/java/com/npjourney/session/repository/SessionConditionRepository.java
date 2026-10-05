package com.npjourney.session.repository;

import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionConditionRepository extends JpaRepository<SessionCondition, String> {

    List<SessionCondition> findByUser_UserIdOrderByCreatedAtDesc(String userId);
}
