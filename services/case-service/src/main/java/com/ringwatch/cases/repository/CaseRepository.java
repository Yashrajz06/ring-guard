package com.ringwatch.cases.repository;

import com.ringwatch.cases.domain.CaseStatus;
import com.ringwatch.cases.model.CaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CaseRepository extends JpaRepository<CaseEntity, String> {

    Optional<CaseEntity> findByAlertId(String alertId);

    List<CaseEntity> findAllByOrderByOpenedAtDesc();

    long countByStatus(CaseStatus status);
}

