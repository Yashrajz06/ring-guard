package com.ringwatch.scoring.repository;

import com.ringwatch.scoring.model.EntityRiskEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface EntityRiskRepository extends JpaRepository<EntityRiskEntity, String> {

    List<EntityRiskEntity> findByEntityIdIn(Collection<String> entityIds);
}

