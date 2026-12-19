package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.domain.ClusterStatus;
import com.ringwatch.graphbuilder.model.ClusterRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ClusterRecordRepository extends JpaRepository<ClusterRecordEntity, String> {

    List<ClusterRecordEntity> findByStatusOrderByClusterIdAsc(ClusterStatus status);

    long countByStatus(ClusterStatus status);
}
