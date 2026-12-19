package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.SnapshotRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SnapshotRecordRepository extends JpaRepository<SnapshotRecordEntity, Long> {

    Optional<SnapshotRecordEntity> findTopByOrderByCreatedAtDescIdDesc();

    List<SnapshotRecordEntity> findAllByOrderByCreatedAtDescIdDesc();
}
