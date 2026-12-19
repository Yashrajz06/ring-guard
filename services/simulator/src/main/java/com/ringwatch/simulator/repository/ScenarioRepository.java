package com.ringwatch.simulator.repository;

import com.ringwatch.simulator.domain.ScenarioStatus;
import com.ringwatch.simulator.model.ScenarioEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScenarioRepository extends JpaRepository<ScenarioEntity, String> {

    Page<ScenarioEntity> findAllByOrderByStartedAtDesc(Pageable pageable);

    boolean existsByStatus(ScenarioStatus status);
}

