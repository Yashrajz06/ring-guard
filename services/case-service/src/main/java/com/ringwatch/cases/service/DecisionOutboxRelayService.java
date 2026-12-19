package com.ringwatch.cases.service;

public interface DecisionOutboxRelayService {

    int relayPendingDecisions();

    long countPending();

    long countPublished();
}

