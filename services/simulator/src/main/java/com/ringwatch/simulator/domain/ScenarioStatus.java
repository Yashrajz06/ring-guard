package com.ringwatch.simulator.domain;

public enum ScenarioStatus {
    RUNNING,
    COMPLETED,
    STOPPED,
    FAILED;

    public boolean isTerminal() {
        return this != RUNNING;
    }
}

