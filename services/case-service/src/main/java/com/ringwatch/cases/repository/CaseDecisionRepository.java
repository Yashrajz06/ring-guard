package com.ringwatch.cases.repository;

import com.ringwatch.cases.model.CaseDecisionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CaseDecisionRepository extends JpaRepository<CaseDecisionEntity, String> {

    List<CaseDecisionEntity> findByCaseIdOrderByDecidedAtDesc(String caseId);
}

