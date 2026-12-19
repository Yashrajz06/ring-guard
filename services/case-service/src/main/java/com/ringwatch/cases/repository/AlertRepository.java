package com.ringwatch.cases.repository;

import com.ringwatch.cases.domain.AlertStatus;
import com.ringwatch.cases.model.AlertEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlertRepository extends JpaRepository<AlertEntity, String> {

    Optional<AlertEntity> findByEventId(String eventId);

    Optional<AlertEntity> findFirstByClusterIdAndStatusInOrderByCreatedAtDesc(
            String clusterId,
            List<AlertStatus> statuses
    );

    List<AlertEntity> findAllByOrderByScoreDescCreatedAtDesc();

    long countByStatus(AlertStatus status);
}

