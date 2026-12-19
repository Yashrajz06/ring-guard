package com.ringwatch.scoring.service;

import com.ringwatch.scoring.response.GraphClusterDetailPayload;
import com.ringwatch.scoring.response.GraphSubgraphPayload;

import java.util.Optional;

public interface GraphBuilderClient {

    Optional<GraphClusterDetailPayload> fetchClusterDetail(String clusterId);

    Optional<GraphSubgraphPayload> fetchClusterSubgraph(String clusterId, int maxNodes);
}

