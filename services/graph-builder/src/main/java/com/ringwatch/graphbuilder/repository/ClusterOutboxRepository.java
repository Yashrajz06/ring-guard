package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.ClusterOutboxEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ClusterOutboxRepository extends JpaRepository<ClusterOutboxEntity, Long> {

    List<ClusterOutboxEntity> findByPublishedAtIsNullOrderByIdAsc(Pageable pageable);

    long countByPublishedAtIsNull();

    long countByPublishedAtIsNotNull();

    Optional<ClusterOutboxEntity> findByEventId(String eventId);

    @Query("SELECT COALESCE(MAX(o.graphVersion), 0) FROM ClusterOutboxEntity o")
    long findMaxGraphVersion();
}

