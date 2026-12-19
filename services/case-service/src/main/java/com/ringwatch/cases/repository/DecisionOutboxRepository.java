package com.ringwatch.cases.repository;

import com.ringwatch.cases.model.DecisionOutboxEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DecisionOutboxRepository extends JpaRepository<DecisionOutboxEntity, Long> {

    List<DecisionOutboxEntity> findByPublishedAtIsNullOrderByIdAsc(Pageable pageable);

    long countByPublishedAtIsNull();

    long countByPublishedAtIsNotNull();
}

