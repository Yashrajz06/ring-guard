package com.ringwatch.graphbuilder.repository;

import com.ringwatch.graphbuilder.model.AccountActivityRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountActivityRecordRepository extends JpaRepository<AccountActivityRecordEntity, String> {
}

