package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.GraphEdgeRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GraphEdgeRepository extends JpaRepository<GraphEdgeRecord, Long> {

    Optional<GraphEdgeRecord> findByAccountIdAndIdentifierId(String accountId, String identifierId);

    List<GraphEdgeRecord> findByIdentifierId(String identifierId);
}
