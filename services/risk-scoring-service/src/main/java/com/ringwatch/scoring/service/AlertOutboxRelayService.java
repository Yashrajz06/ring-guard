package com.ringwatch.scoring.service;

public interface AlertOutboxRelayService {

    int relayPendingAlerts();

    long countPending();

    long countPublished();
}

