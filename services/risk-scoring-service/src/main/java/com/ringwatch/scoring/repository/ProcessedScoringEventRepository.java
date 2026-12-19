package com.ringwatch.scoring.repository;

import com.ringwatch.scoring.model.ProcessedScoringEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedScoringEventRepository extends JpaRepository<ProcessedScoringEventEntity, String> {
}

