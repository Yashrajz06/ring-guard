package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.GraphEntityRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GraphEntityRepository extends JpaRepository<GraphEntityRecord, String> {
}

