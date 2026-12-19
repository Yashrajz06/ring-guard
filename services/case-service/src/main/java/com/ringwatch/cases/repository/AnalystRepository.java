package com.ringwatch.cases.repository;

import com.ringwatch.cases.model.AnalystEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AnalystRepository extends JpaRepository<AnalystEntity, String> {

    Optional<AnalystEntity> findByEmailIgnoreCase(String email);
}

