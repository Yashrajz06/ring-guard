package com.ringwatch.cases.repository;

import com.ringwatch.cases.model.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {

    List<AuditLogEntity> findAllByOrderByAtDescIdDesc();
}

