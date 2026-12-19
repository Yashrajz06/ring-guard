package com.ringwatch.scoring.repository;

import com.ringwatch.scoring.model.AlertOutboxEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AlertOutboxRepository extends JpaRepository<AlertOutboxEntity, Long> {

    List<AlertOutboxEntity> findByPublishedAtIsNullOrderByIdAsc(Pageable pageable);

    long countByPublishedAtIsNull();

    long countByPublishedAtIsNotNull();
}

