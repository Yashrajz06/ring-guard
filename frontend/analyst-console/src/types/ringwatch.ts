export type EntityType =
  | "ACCOUNT"
  | "DEVICE"
  | "CARD"
  | "IP"
  | "PHONE"
  | "EMAIL"
  | "ADDRESS";

export type AnalystRole = "ANALYST" | "LEAD" | "ADMIN";

export type AlertPriority = "CRITICAL" | "HIGH" | "MEDIUM" | "LOW";

export type AlertStatus =
  | "OPEN"
  | "IN_REVIEW"
  | "CONFIRMED_FRAUD"
  | "DISMISSED"
  | "NEEDS_INFO";

export type DecisionType = "CONFIRMED_FRAUD" | "DISMISSED" | "NEEDS_INFO";

export type FraudPattern =
  | "ACCOUNT_FARM"
  | "CARD_TESTING"
  | "MULE_NETWORK"
  | "SLOW_BURN_RING";

export interface AnalystProfile {
  id: string;
  email: string;
  display_name: string;
  role: AnalystRole;
  created_at: string;
}

export interface AuthTokenResponse {
  access_token: string;
  refresh_token: string;
  token_type: string;
  expires_in_seconds: number;
  analyst: AnalystProfile;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
  has_next: boolean;
}

export interface AlertReasonSummary {
  code: string;
  description: string;
  contribution: number;
}

export interface AlertItem {
  id: string;
  case_id: string;
  cluster_id: string;
  score: number;
  threshold: number;
  account_count: number;
  priority: AlertPriority;
  status: AlertStatus;
  top_reasons: AlertReasonSummary[];
  triggering_event_id?: string;
  triggering_event_received_at?: string;
  event_to_alert_latency_ms?: number;
  created_at: string;
  updated_at: string;
}

export interface CaseDecisionItem {
  id: string;
  case_id: string;
  alert_id: string;
  cluster_id: string;
  analyst_id: string;
  analyst_email: string;
  decision: DecisionType;
  note?: string;
  entity_ids: string[];
  reason_codes: string[];
  decided_at: string;
}

export interface CaseItem {
  id: string;
  alert_id: string;
  cluster_id: string;
  assignee?: string;
  status: string;
  alert?: AlertItem;
  decisions: CaseDecisionItem[];
  opened_at: string;
  updated_at: string;
  closed_at?: string;
}

export interface ClusterDetail {
  cluster_id: string;
  size: number;
  account_count: number;
  account_ids: string[];
  strong_edge_count: number;
  supporting_edge_count: number;
  avg_strong_edge_weight: number;
  avg_edge_weight: number;
  unique_device_count: number;
  shared_device_count: number;
  unique_card_count: number;
  shared_card_count: number;
  total_logins: number;
  total_payments: number;
  total_chargebacks: number;
  total_payment_amount: number;
  graph_version: number;
  created_at: string;
  updated_at: string;
}

export interface SubgraphNode {
  id: string;
  type: EntityType;
  value: string;
  label: string;
  degree: number;
  supernode: boolean;
  in_core_cluster: boolean;
  first_seen: string;
  last_seen: string;
}

export interface SubgraphEdge {
  source: string;
  target: string;
  identifier_type: EntityType;
  weight: number;
  count: number;
  strength: "STRONG" | "SUPPORTING";
  first_seen: string;
  last_seen: string;
}

export interface SubgraphResponse {
  cluster_id: string;
  total_cluster_nodes: number;
  total_cluster_edges: number;
  max_nodes_applied: number;
  truncated: boolean;
  nodes: SubgraphNode[];
  edges: SubgraphEdge[];
}

export interface RankedReasonItem {
  code: string;
  metric_key: string;
  description: string;
  feature_value: number;
  base_weight: number;
  multiplier: number;
  effective_weight: number;
  contribution: number;
}

export interface ScoreHistoryPoint {
  score_id: number;
  graph_version: number;
  score: number;
  alert_raised: boolean;
  account_count: number;
  computed_at: string;
}

export interface ClusterExplanation {
  cluster_id: string;
  graph_version: number;
  score: number;
  threshold: number;
  alert_raised: boolean;
  account_count: number;
  features: Record<string, number>;
  ranked_reasons: RankedReasonItem[];
  score_history: ScoreHistoryPoint[];
  computed_at: string;
}

export interface EntityNodeItem {
  id: string;
  type: EntityType;
  value: string;
  degree: number;
  supernode: boolean;
  cluster_id?: string | null;
  first_seen: string;
  last_seen: string;
}

export interface NeighborEdgeItem {
  account_id: string;
  identifier_id: string;
  identifier_type: EntityType;
  weight: number;
  count: number;
  strength: "STRONG" | "SUPPORTING";
  first_seen: string;
  last_seen: string;
}

export interface EntityNeighborhoodResponse {
  entity: EntityNodeItem;
  containing_cluster_id?: string | null;
  edges: NeighborEdgeItem[];
  neighbors: EntityNodeItem[];
}

export interface EntityRiskResponse {
  entity_id: string;
  entity_type: EntityType;
  risk: number;
  source: string;
  hop_depth: number;
  updated_at: string;
}

export interface PatternWeightItem {
  reason_code: string;
  metric_key: string;
  base_weight: number;
  multiplier: number;
  effective_weight: number;
  dismissal_count: number;
  updated_at: string;
}

export interface OpsStatsResponse {
  total_alerts: number;
  open_alerts: number;
  in_review_alerts: number;
  confirmed_fraud_alerts: number;
  dismissed_alerts: number;
  open_cases: number;
  closed_cases: number;
  total_decisions: number;
  audit_log_entries: number;
  pending_decision_outbox: number;
  published_decisions: number;
  avg_event_to_alert_latency_ms: number;
  p95_event_to_alert_latency_ms: number;
  sampled_at: string;
}

export interface GraphStatsResponse {
  node_count: number;
  account_count: number;
  edge_count: number;
  cluster_count: number;
  supernode_count: number;
  graph_version: number;
  events_processed: number;
  duplicate_events: number;
  late_events: number;
  cluster_changes_emitted: number;
  pending_outbox_count: number;
  published_cluster_changes: number;
  sampled_at: string;
}

export interface AuditLogItem {
  id: number;
  actor: string;
  actor_role: AnalystRole;
  action: string;
  target: string;
  details: Record<string, unknown>;
  at: string;
}

export interface ScenarioSummary {
  id: string;
  seed: number;
  status: string;
  delivery_mode: string;
  total_events_planned: number;
  events_emitted: number;
  events_failed: number;
  injected_ring_count: number;
  hard_negative_count: number;
  started_at: string;
  completed_at?: string;
}

export interface EvaluationResult {
  scenario_id: string;
  seed: number;
  injected_ring_count: number;
  detected_ring_count: number;
  ring_recall: number;
  true_positive_accounts: number;
  false_positive_accounts: number;
  false_negative_accounts: number;
  account_precision: number;
  account_recall: number;
  account_f1: number;
  hard_negative_total_accounts: number;
  hard_negative_flagged_accounts: number;
  hard_negative_false_positive_rate: number;
  evaluated_at: string;
}

