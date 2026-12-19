package com.ringwatch.scoring.repository;

import com.ringwatch.scoring.model.PatternWeightEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PatternWeightRepository extends JpaRepository<PatternWeightEntity, String> {

    List<PatternWeightEntity> findAllByOrderByReasonCodeAsc();
}

