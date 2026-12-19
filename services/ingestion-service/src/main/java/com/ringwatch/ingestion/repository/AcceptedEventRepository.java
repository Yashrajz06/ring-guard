package com.ringwatch.ingestion.repository;

import com.ringwatch.ingestion.model.AcceptedEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AcceptedEventRepository extends JpaRepository<AcceptedEventEntity, Long> {

    Optional<AcceptedEventEntity> findByEventId(String eventId);
}

