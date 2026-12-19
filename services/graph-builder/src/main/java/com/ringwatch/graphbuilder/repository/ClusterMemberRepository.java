package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.ClusterMemberEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ClusterMemberRepository extends JpaRepository<ClusterMemberEntity, Long> {

    List<ClusterMemberEntity> findByClusterId(String clusterId);

    void deleteByClusterId(String clusterId);
}

