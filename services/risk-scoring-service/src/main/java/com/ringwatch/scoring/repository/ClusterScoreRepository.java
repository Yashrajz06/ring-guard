package com.ringwatch.scoring.repository;

import com.ringwatch.scoring.model.ClusterScoreEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClusterScoreRepository extends JpaRepository<ClusterScoreEntity, Long> {

    Optional<ClusterScoreEntity> findFirstByClusterIdOrderByComputedAtDescIdDesc(String clusterId);

    Optional<ClusterScoreEntity> findFirstByClusterIdAndAlertRaisedTrueOrderByComputedAtDescIdDesc(String clusterId);

    List<ClusterScoreEntity> findByClusterIdOrderByComputedAtAscIdAsc(String clusterId);

    List<ClusterScoreEntity> findByClusterIdOrderByComputedAtDescIdDesc(String clusterId);
}

