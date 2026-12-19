package com.ringwatch.simulator.repository;

import com.ringwatch.simulator.model.GroundTruthHardNegativeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GroundTruthHardNegativeRepository extends JpaRepository<GroundTruthHardNegativeEntity, Long> {

    List<GroundTruthHardNegativeEntity> findByScenarioIdOrderByGroupIdAsc(String scenarioId);

    int countByScenarioId(String scenarioId);
}

