import {
  AlertItem,
  AuditLogItem,
  AuthTokenResponse,
  CaseItem,
  ClusterDetail,
  ClusterExplanation,
  DecisionType,
  EntityNeighborhoodResponse,
  EntityRiskResponse,
  EntityType,
  EvaluationResult,
  FraudPattern,
  GraphStatsResponse,
  OpsStatsResponse,
  PageResponse,
  PatternWeightItem,
  ScenarioSummary,
  SubgraphResponse
} from "@/types/ringwatch";

const GATEWAY_URL =
  process.env.NEXT_PUBLIC_RINGWATCH_API_URL || "http://localhost:8080";

async function apiFetch<T>(
  path: string,
  token: string | null,
  init?: RequestInit
): Promise<T> {
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    ...(init?.headers as Record<string, string> | undefined)
  };
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }
  const res = await fetch(`${GATEWAY_URL}${path}`, {
    ...init,
    headers
  });
  if (!res.ok) {
    let message = `HTTP ${res.status}`;
    try {
      const errBody = await res.json();
      if (errBody.message) message = errBody.message;
    } catch {
      // ignore
    }
    throw new Error(message);
  }
  return (await res.json()) as T;
}

export const RingWatchApi = {
  login: (email: string, password: string) =>
    apiFetch<AuthTokenResponse>("/v1/auth/login", null, {
      method: "POST",
      body: JSON.stringify({ email, password })
    }),

  listAlerts: (token: string | null, status?: string, minScore?: number) => {
    const params = new URLSearchParams();
    if (status && status !== "ALL") params.set("status", status);
    if (minScore !== undefined && minScore > 0)
      params.set("minScore", String(minScore));
    const q = params.toString() ? `?${params.toString()}` : "";
    return apiFetch<PageResponse<AlertItem>>(`/v1/alerts${q}`, token);
  },

  getCase: (token: string | null, caseId: string) =>
    apiFetch<CaseItem>(`/v1/cases/${caseId}`, token),

  assignCase: (token: string | null, caseId: string, assigneeEmail: string) =>
    apiFetch<CaseItem>(`/v1/cases/${caseId}/assign`, token, {
      method: "POST",
      body: JSON.stringify({ assignee_email: assigneeEmail })
    }),

  submitDecision: (
    token: string | null,
    caseId: string,
    decision: DecisionType,
    note: string,
    entityIds: string[],
    reasonCodes: string[]
  ) =>
    apiFetch<CaseItem>(`/v1/cases/${caseId}/decision`, token, {
      method: "POST",
      body: JSON.stringify({
        decision,
        note,
        entity_ids: entityIds,
        reason_codes: reasonCodes
      })
    }),

  getClusterDetail: (token: string | null, clusterId: string) =>
    apiFetch<ClusterDetail>(`/v1/clusters/${clusterId}`, token),

  getClusterSubgraph: (
    token: string | null,
    clusterId: string,
    maxNodes: number
  ) =>
    apiFetch<SubgraphResponse>(
      `/v1/clusters/${clusterId}/graph?maxNodes=${maxNodes}`,
      token
    ),

  getClusterExplanation: (token: string | null, clusterId: string) =>
    apiFetch<ClusterExplanation>(
      `/v1/clusters/${clusterId}/explanation`,
      token
    ),

  rescoreCluster: (token: string | null, clusterId: string) =>
    apiFetch<ClusterExplanation>(`/v1/clusters/${clusterId}/score`, token, {
      method: "POST",
      body: JSON.stringify({ force_alert: false })
    }),

  lookupEntity: (
    token: string | null,
    type: EntityType,
    identifier: string,
    raw: boolean
  ) =>
    apiFetch<EntityNeighborhoodResponse>(
      `/v1/entities/${type}/${encodeURIComponent(identifier)}?raw=${raw}`,
      token
    ),

  lookupEntityRisk: (
    token: string | null,
    type: EntityType,
    identifier: string,
    raw: boolean
  ) =>
    apiFetch<EntityRiskResponse>(
      `/v1/entities/${type}/${encodeURIComponent(identifier)}/risk?raw=${raw}`,
      token
    ),

  getGraphStats: (token: string | null) =>
    apiFetch<GraphStatsResponse>("/v1/graph/stats", token),

  createSnapshot: (token: string | null) =>
    apiFetch<Record<string, unknown>>("/v1/graph/snapshots", token, {
      method: "POST"
    }),

  triggerRebuild: (token: string | null) =>
    apiFetch<Record<string, unknown>>("/v1/graph/rebuild", token, {
      method: "POST",
      body: JSON.stringify({})
    }),

  getPatternWeights: (token: string | null) =>
    apiFetch<PatternWeightItem[]>("/v1/scoring/weights", token),

  getOpsStats: (token: string | null) =>
    apiFetch<OpsStatsResponse>("/v1/ops/stats", token),

  getAuditLog: (token: string | null) =>
    apiFetch<PageResponse<AuditLogItem>>("/v1/audit?page=0&size=25", token),

  listScenarios: (token: string | null) =>
    apiFetch<PageResponse<ScenarioSummary>>("/v1/sim/scenarios", token),

  startScenario: (
    token: string | null,
    seed: number,
    pattern: FraudPattern,
    ringSize: number,
    eventsPerSecond: number
  ) =>
    apiFetch<ScenarioSummary>("/v1/sim/scenarios", token, {
      method: "POST",
      body: JSON.stringify({
        seed,
        events_per_second: eventsPerSecond,
        rings: [
          {
            pattern,
            ring_size: ringSize,
            shared_devices: 3,
            shared_cards: pattern === "CARD_TESTING" ? 8 : 2
          }
        ]
      })
    }),

  evaluateScenario: (
    token: string | null,
    scenarioId: string,
    detectedClusters: { cluster_id: string; account_ids: string[] }[]
  ) =>
    apiFetch<EvaluationResult>(
      `/v1/sim/scenarios/${scenarioId}/evaluation`,
      token,
      {
        method: "POST",
        body: JSON.stringify({ detected_clusters: detectedClusters })
      }
    )
};

