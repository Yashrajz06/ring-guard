package com.ringwatch.simulator.repository;

import com.ringwatch.simulator.model.GroundTruthRingEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GroundTruthRingRepository extends JpaRepository<GroundTruthRingEntity, Long> {

    List<GroundTruthRingEntity> findByScenarioIdOrderByRingIdAsc(String scenarioId);

    int countByScenarioId(String scenarioId);
}

