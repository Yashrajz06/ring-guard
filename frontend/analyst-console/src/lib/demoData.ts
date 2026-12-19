import {
  AlertItem,
  AuditLogItem,
  CaseItem,
  ClusterDetail,
  ClusterExplanation,
  EvaluationResult,
  GraphStatsResponse,
  OpsStatsResponse,
  PatternWeightItem,
  SubgraphResponse
} from "@/types/ringwatch";

export const DEMO_ALERTS: AlertItem[] = [
  {
    id: "alt_000001",
    case_id: "case_000001",
    cluster_id: "cl_000001",
    score: 0.9462,
    threshold: 0.65,
    account_count: 25,
    priority: "CRITICAL",
    status: "OPEN",
    top_reasons: [
      {
        code: "SHARED_DEVICES",
        description: "25 accounts share 3 devices (8.3 accounts/device)",
        contribution: 0.241
      },
      {
        code: "CHARGEBACK_RATE",
        description: "2 chargebacks across 25 payments (8.0%)",
        contribution: 0.241
      },
      {
        code: "SHARED_CARDS",
        description: "2 of 2 cards shared across 25 accounts",
        contribution: 0.214
      },
      {
        code: "CREATION_BURST",
        description: "25 of 25 accounts created within 60 minutes",
        contribution: 0.188
      }
    ],
    triggering_event_id: "evt_farm_pay_24",
    triggering_event_received_at: "2026-11-06T12:23:01Z",
    event_to_alert_latency_ms: 84,
    created_at: "2026-11-06T12:23:01Z",
    updated_at: "2026-11-06T12:23:01Z"
  },
  {
    id: "alt_000002",
    case_id: "case_000002",
    cluster_id: "cl_000002",
    score: 0.8615,
    threshold: 0.65,
    account_count: 12,
    priority: "HIGH",
    status: "IN_REVIEW",
    top_reasons: [
      {
        code: "SHARED_CARDS",
        description: "8 of 8 cards shared across 12 accounts",
        contribution: 0.268
      },
      {
        code: "HIGH_VELOCITY",
        description: "18.4 events/account/hour across 12 accounts",
        contribution: 0.201
      },
      {
        code: "SHARED_DEVICES",
        description: "12 accounts share 2 devices (6.0 accounts/device)",
        contribution: 0.228
      }
    ],
    triggering_event_id: "evt_cardtest_91",
    triggering_event_received_at: "2026-11-06T12:31:10Z",
    event_to_alert_latency_ms: 112,
    created_at: "2026-11-06T12:31:10Z",
    updated_at: "2026-11-06T12:35:00Z"
  },
  {
    id: "alt_000003",
    case_id: "case_000003",
    cluster_id: "cl_000003",
    score: 0.824,
    threshold: 0.65,
    account_count: 15,
    priority: "HIGH",
    status: "CONFIRMED_FRAUD",
    top_reasons: [
      {
        code: "CONFIRMED_FRAUD_NEIGHBORS",
        description:
          "4 cluster/neighbor entities linked to confirmed fraud (max risk 1.00)",
        contribution: 0.312
      },
      {
        code: "SHARED_DEVICES",
        description: "15 accounts share 3 devices (5.0 accounts/device)",
        contribution: 0.234
      }
    ],
    triggering_event_id: "evt_slowburn_44",
    triggering_event_received_at: "2026-11-06T12:40:12Z",
    event_to_alert_latency_ms: 95,
    created_at: "2026-11-06T12:40:12Z",
    updated_at: "2026-11-06T12:48:00Z"
  }
];

export const DEMO_CLUSTER_DETAIL: Record<string, ClusterDetail> = {
  cl_000001: {
    cluster_id: "cl_000001",
    size: 30,
    account_count: 25,
    account_ids: Array.from({ length: 25 }, (_, i) =>
      `farm_acc_${String(i).padStart(2, "0")}`
    ),
    strong_edge_count: 50,
    supporting_edge_count: 25,
    avg_strong_edge_weight: 4.82,
    avg_edge_weight: 3.41,
    unique_device_count: 3,
    shared_device_count: 3,
    unique_card_count: 2,
    shared_card_count: 2,
    total_logins: 25,
    total_payments: 25,
    total_chargebacks: 2,
    total_payment_amount: 37500,
    graph_version: 179,
    created_at: "2026-11-06T12:15:00Z",
    updated_at: "2026-11-06T12:23:00Z"
  }
};

export function buildDemoSubgraph(
  clusterId: string,
  maxNodes: number
): SubgraphResponse {
  const nodes: SubgraphResponse["nodes"] = [
    {
      id: "DEVICE:a91f82c1e4091b22",
      type: "DEVICE",
      value: "a91f82c1e4091b22",
      label: "device:a91f82c1…",
      degree: 9,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:15:00Z",
      last_seen: "2026-11-06T12:22:00Z"
    },
    {
      id: "DEVICE:b83d19f077c43e10",
      type: "DEVICE",
      value: "b83d19f077c43e10",
      label: "device:b83d19f0…",
      degree: 8,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:15:20Z",
      last_seen: "2026-11-06T12:22:20Z"
    },
    {
      id: "DEVICE:c44e92a110f88d04",
      type: "DEVICE",
      value: "c44e92a110f88d04",
      label: "device:c44e92a1…",
      degree: 8,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:15:40Z",
      last_seen: "2026-11-06T12:22:40Z"
    },
    {
      id: "CARD:77c2019ab45e9911",
      type: "CARD",
      value: "77c2019ab45e9911",
      label: "card:77c2019a…",
      degree: 13,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:16:00Z",
      last_seen: "2026-11-06T12:23:00Z"
    },
    {
      id: "CARD:99e1440bc12a8832",
      type: "CARD",
      value: "99e1440bc12a8832",
      label: "card:99e1440b…",
      degree: 12,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:16:20Z",
      last_seen: "2026-11-06T12:23:00Z"
    },
    {
      id: "IP:f00dbabe99112233",
      type: "IP",
      value: "f00dbabe99112233",
      label: "ip:f00dbabe… (SUPERNODE)",
      degree: 90,
      supernode: true,
      in_core_cluster: false,
      first_seen: "2026-11-06T12:05:00Z",
      last_seen: "2026-11-06T12:23:00Z"
    }
  ];

  const devIds = [
    "DEVICE:a91f82c1e4091b22",
    "DEVICE:b83d19f077c43e10",
    "DEVICE:c44e92a110f88d04"
  ];
  const cardIds = ["CARD:77c2019ab45e9911", "CARD:99e1440bc12a8832"];
  const edges: SubgraphResponse["edges"] = [];

  for (let i = 0; i < 25; i++) {
    const accId = `ACCOUNT:farm_acc_${String(i).padStart(2, "0")}`;
    nodes.push({
      id: accId,
      type: "ACCOUNT",
      value: `farm_acc_${String(i).padStart(2, "0")}`,
      label: `farm_acc_${String(i).padStart(2, "0")}`,
      degree: 3,
      supernode: false,
      in_core_cluster: true,
      first_seen: "2026-11-06T12:15:00Z",
      last_seen: "2026-11-06T12:23:00Z"
    });
    edges.push({
      source: accId,
      target: devIds[i % 3],
      identifier_type: "DEVICE",
      weight: 4.95,
      count: 2,
      strength: "STRONG",
      first_seen: "2026-11-06T12:15:00Z",
      last_seen: "2026-11-06T12:22:00Z"
    });
    edges.push({
      source: accId,
      target: cardIds[i % 2],
      identifier_type: "CARD",
      weight: 4.58,
      count: 1,
      strength: "STRONG",
      first_seen: "2026-11-06T12:16:00Z",
      last_seen: "2026-11-06T12:23:00Z"
    });
    if (i < 8) {
      edges.push({
        source: accId,
        target: "IP:f00dbabe99112233",
        identifier_type: "IP",
        weight: 0.28,
        count: 1,
        strength: "SUPPORTING",
        first_seen: "2026-11-06T12:15:00Z",
        last_seen: "2026-11-06T12:22:00Z"
      });
    }
  }

  const slicedNodes = nodes.slice(0, maxNodes);
  const selectedSet = new Set(slicedNodes.map((n) => n.id));
  const filteredEdges = edges.filter(
    (e) => selectedSet.has(e.source) && selectedSet.has(e.target)
  );

  return {
    cluster_id: clusterId,
    total_cluster_nodes: nodes.length,
    total_cluster_edges: edges.length,
    max_nodes_applied: maxNodes,
    truncated: slicedNodes.length < nodes.length,
    nodes: slicedNodes,
    edges: filteredEdges
  };
}

export const DEMO_EXPLANATION: ClusterExplanation = {
  cluster_id: "cl_000001",
  graph_version: 179,
  score: 0.9462,
  threshold: 0.65,
  alert_raised: true,
  account_count: 25,
  features: {
    account_count: 1.0,
    accounts_per_device: 1.0,
    creation_burst: 1.0,
    shared_card_ratio: 1.0,
    chargeback_rate: 1.0,
    velocity: 0.42,
    confirmed_fraud_neighbors: 0.0,
    avg_edge_weight: 0.7712
  },
  ranked_reasons: [
    {
      code: "SHARED_DEVICES",
      metric_key: "accounts_per_device",
      description: "25 accounts share 3 devices (8.3 accounts/device)",
      feature_value: 1.0,
      base_weight: 0.45,
      multiplier: 1.0,
      effective_weight: 0.45,
      contribution: 0.1971
    },
    {
      code: "CHARGEBACK_RATE",
      metric_key: "chargeback_rate",
      description: "2 chargebacks across 25 payments (8.0%)",
      feature_value: 1.0,
      base_weight: 0.45,
      multiplier: 1.0,
      effective_weight: 0.45,
      contribution: 0.1971
    },
    {
      code: "SHARED_CARDS",
      metric_key: "shared_card_ratio",
      description: "2 of 2 cards shared across 25 accounts",
      feature_value: 1.0,
      base_weight: 0.4,
      multiplier: 1.0,
      effective_weight: 0.4,
      contribution: 0.1752
    },
    {
      code: "CREATION_BURST",
      metric_key: "creation_burst",
      description: "25 of 25 accounts created within 60 minutes",
      feature_value: 1.0,
      base_weight: 0.35,
      multiplier: 1.0,
      effective_weight: 0.35,
      contribution: 0.1533
    },
    {
      code: "ACCOUNT_COUNT",
      metric_key: "account_count",
      description: "25 connected accounts in cluster",
      feature_value: 1.0,
      base_weight: 0.25,
      multiplier: 1.0,
      effective_weight: 0.25,
      contribution: 0.1095
    },
    {
      code: "STRONG_EVIDENCE_WEIGHT",
      metric_key: "avg_edge_weight",
      description:
        "Strong identifier evidence across 50 edges (avg IDF weight 4.82)",
      feature_value: 0.7712,
      base_weight: 0.25,
      multiplier: 1.0,
      effective_weight: 0.25,
      contribution: 0.0844
    },
    {
      code: "HIGH_VELOCITY",
      metric_key: "velocity",
      description: "4.2 events/account/hour across 25 accounts",
      feature_value: 0.42,
      base_weight: 0.2,
      multiplier: 1.0,
      effective_weight: 0.2,
      contribution: 0.0296
    },
    {
      code: "CONFIRMED_FRAUD_NEIGHBORS",
      metric_key: "confirmed_fraud_neighbors",
      description: "No confirmed-fraud entities in neighborhood",
      feature_value: 0.0,
      base_weight: 0.6,
      multiplier: 1.0,
      effective_weight: 0.6,
      contribution: 0.0
    }
  ],
  score_history: [
    {
      score_id: 1,
      graph_version: 135,
      score: 0.6812,
      alert_raised: true,
      account_count: 6,
      computed_at: "2026-11-06T12:17:00Z"
    },
    {
      score_id: 2,
      graph_version: 155,
      score: 0.842,
      alert_raised: true,
      account_count: 14,
      computed_at: "2026-11-06T12:20:00Z"
    },
    {
      score_id: 3,
      graph_version: 179,
      score: 0.9462,
      alert_raised: true,
      account_count: 25,
      computed_at: "2026-11-06T12:23:01Z"
    }
  ],
  computed_at: "2026-11-06T12:23:01Z"
};

export const DEMO_CASE: CaseItem = {
  id: "case_000001",
  alert_id: "alt_000001",
  cluster_id: "cl_000001",
  assignee: "analyst@ringwatch.io",
  status: "IN_REVIEW",
  alert: DEMO_ALERTS[0],
  decisions: [],
  opened_at: "2026-11-06T12:23:01Z",
  updated_at: "2026-11-06T12:25:00Z"
};

export const DEMO_GRAPH_STATS: GraphStatsResponse = {
  node_count: 412,
  account_count: 252,
  edge_count: 685,
  cluster_count: 4,
  supernode_count: 1,
  graph_version: 179,
  events_processed: 840,
  duplicate_events: 3,
  late_events: 1,
  cluster_changes_emitted: 29,
  pending_outbox_count: 0,
  published_cluster_changes: 29,
  sampled_at: "2026-11-06T12:45:00Z"
};

export const DEMO_OPS_STATS: OpsStatsResponse = {
  total_alerts: 4,
  open_alerts: 2,
  in_review_alerts: 1,
  confirmed_fraud_alerts: 1,
  dismissed_alerts: 0,
  open_cases: 3,
  closed_cases: 1,
  total_decisions: 1,
  audit_log_entries: 14,
  pending_decision_outbox: 0,
  published_decisions: 1,
  avg_event_to_alert_latency_ms: 94.5,
  p95_event_to_alert_latency_ms: 118,
  sampled_at: "2026-11-06T12:45:00Z"
};

export const DEMO_WEIGHTS: PatternWeightItem[] = [
  {
    reason_code: "CONFIRMED_FRAUD_NEIGHBORS",
    metric_key: "confirmed_fraud_neighbors",
    base_weight: 0.6,
    multiplier: 1.0,
    effective_weight: 0.6,
    dismissal_count: 0,
    updated_at: "2026-11-06T12:00:00Z"
  },
  {
    reason_code: "SHARED_DEVICES",
    metric_key: "accounts_per_device",
    base_weight: 0.45,
    multiplier: 1.0,
    effective_weight: 0.45,
    dismissal_count: 0,
    updated_at: "2026-11-06T12:00:00Z"
  },
  {
    reason_code: "CHARGEBACK_RATE",
    metric_key: "chargeback_rate",
    base_weight: 0.45,
    multiplier: 1.0,
    effective_weight: 0.45,
    dismissal_count: 0,
    updated_at: "2026-11-06T12:00:00Z"
  },
  {
    reason_code: "SHARED_CARDS",
    metric_key: "shared_card_ratio",
    base_weight: 0.4,
    multiplier: 1.0,
    effective_weight: 0.4,
    dismissal_count: 0,
    updated_at: "2026-11-06T12:00:00Z"
  },
  {
    reason_code: "CREATION_BURST",
    metric_key: "creation_burst",
    base_weight: 0.35,
    multiplier: 1.0,
    effective_weight: 0.35,
    dismissal_count: 0,
    updated_at: "2026-11-06T12:00:00Z"
  }
];

export const DEMO_AUDIT_LOGS: AuditLogItem[] = [
  {
    id: 14,
    actor: "analyst@ringwatch.io",
    actor_role: "ANALYST",
    action: "CASE_DECISION_CONFIRMED_FRAUD",
    target: "case_000003",
    details: {
      decision: "CONFIRMED_FRAUD",
      clusterId: "cl_000003",
      note: "Confirmed slow-burn mule ring sharing 3 devices."
    },
    at: "2026-11-06T12:48:00Z"
  },
  {
    id: 13,
    actor: "lead@ringwatch.io",
    actor_role: "LEAD",
    action: "CASE_ASSIGNED",
    target: "case_000001",
    details: { assignee: "analyst@ringwatch.io", clusterId: "cl_000001" },
    at: "2026-11-06T12:25:00Z"
  },
  {
    id: 12,
    actor: "system:risk-scoring",
    actor_role: "ADMIN",
    action: "ALERT_AND_CASE_CREATED",
    target: "case_000001",
    details: { alertId: "alt_000001", clusterId: "cl_000001", score: 0.9462 },
    at: "2026-11-06T12:23:01Z"
  }
];

export const DEMO_EVALUATION: EvaluationResult = {
  scenario_id: "scen_demo_42",
  seed: 42,
  injected_ring_count: 4,
  detected_ring_count: 4,
  ring_recall: 1.0,
  true_positive_accounts: 62,
  false_positive_accounts: 0,
  false_negative_accounts: 0,
  account_precision: 1.0,
  account_recall: 1.0,
  account_f1: 1.0,
  hard_negative_total_accounts: 108,
  hard_negative_flagged_accounts: 0,
  hard_negative_false_positive_rate: 0.0,
  evaluated_at: "2026-11-06T12:45:00Z"
};

