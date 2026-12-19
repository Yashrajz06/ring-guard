package com.ringwatch.graphbuilder.service;

public interface ClusterOutboxRelayService {

    int relayPendingChanges();

    long countPending();

    long countPublished();
}

