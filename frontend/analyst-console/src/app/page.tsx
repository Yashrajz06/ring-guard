"use client";

import React, { useCallback, useEffect, useState } from "react";
import { GraphExplorer } from "@/components/GraphExplorer";
import { RingWatchApi } from "@/lib/api";
import {
  buildDemoSubgraph,
  DEMO_ALERTS,
  DEMO_AUDIT_LOGS,
  DEMO_CASE,
  DEMO_CLUSTER_DETAIL,
  DEMO_EVALUATION,
  DEMO_EXPLANATION,
  DEMO_GRAPH_STATS,
  DEMO_OPS_STATS,
  DEMO_WEIGHTS
} from "@/lib/demoData";
import {
  AlertItem,
  AnalystProfile,
  AuditLogItem,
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
  PatternWeightItem,
  ScenarioSummary,
  SubgraphResponse
} from "@/types/ringwatch";

type ConsoleTab =
  | "QUEUE"
  | "CLUSTER"
  | "CASE"
  | "ENTITY_SEARCH"
  | "SIMULATOR"
  | "OPS";

export default function RingWatchConsolePage() {
  const [token, setToken] = useState<string | null>(null);
  const [analyst, setAnalyst] = useState<AnalystProfile>({
    id: "usr_admin_01",
    email: "admin@ringwatch.io",
    display_name: "Yashraj Admin",
    role: "ADMIN",
    created_at: "2026-11-06T12:00:00Z"
  });
  const [loginEmail, setLoginEmail] = useState("admin@ringwatch.io");
  const [loginPassword, setLoginPassword] = useState("RingWatch#2026");
  const [backendConnected, setBackendConnected] = useState<boolean>(false);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);

  const [activeTab, setActiveTab] = useState<ConsoleTab>("QUEUE");
  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [minScoreFilter, setMinScoreFilter] = useState<number>(0);

  const [alerts, setAlerts] = useState<AlertItem[]>(DEMO_ALERTS);
  const [selectedClusterId, setSelectedClusterId] = useState<string>("cl_000001");
  const [clusterDetail, setClusterDetail] = useState<ClusterDetail>(
    DEMO_CLUSTER_DETAIL.cl_000001
  );
  const [maxNodes, setMaxNodes] = useState<number>(120);
  const [subgraph, setSubgraph] = useState<SubgraphResponse>(() =>
    buildDemoSubgraph("cl_000001", 120)
  );
  const [explanation, setExplanation] =
    useState<ClusterExplanation>(DEMO_EXPLANATION);

  const [activeCase, setActiveCase] = useState<CaseItem>(DEMO_CASE);
  const [decisionNote, setDecisionNote] = useState<string>("");
  const [assigneeInput, setAssigneeInput] = useState<string>(
    "analyst@ringwatch.io"
  );

  const [searchType, setSearchType] = useState<EntityType>("DEVICE");
  const [searchValue, setSearchValue] = useState<string>("farm_dev_0");
  const [searchRaw, setSearchRaw] = useState<boolean>(true);
  const [entityNeighborhood, setEntityNeighborhood] =
    useState<EntityNeighborhoodResponse | null>(null);
  const [entityRisk, setEntityRisk] = useState<EntityRiskResponse | null>(null);

  const [simSeed, setSimSeed] = useState<number>(42);
  const [simPattern, setSimPattern] = useState<FraudPattern>("ACCOUNT_FARM");
  const [simRingSize, setSimRingSize] = useState<number>(25);
  const [simEps, setSimEps] = useState<number>(200);
  const [scenarios, setScenarios] = useState<ScenarioSummary[]>([]);
  const [evaluation, setEvaluation] =
    useState<EvaluationResult>(DEMO_EVALUATION);

  const [graphStats, setGraphStats] =
    useState<GraphStatsResponse>(DEMO_GRAPH_STATS);
  const [opsStats, setOpsStats] = useState<OpsStatsResponse>(DEMO_OPS_STATS);
  const [weights, setWeights] = useState<PatternWeightItem[]>(DEMO_WEIGHTS);
  const [auditLogs, setAuditLogs] = useState<AuditLogItem[]>(DEMO_AUDIT_LOGS);

  const handleLogin = async (emailOverride?: string) => {
    const email = emailOverride ?? loginEmail;
    try {
      const res = await RingWatchApi.login(email, loginPassword);
      setToken(res.access_token);
      setAnalyst(res.analyst);
      setBackendConnected(true);
      setStatusBanner(`Signed in against live Gateway as ${res.analyst.email} (${res.analyst.role})`);
    } catch {
      const fallbackRole = email.startsWith("analyst")
        ? "ANALYST"
        : email.startsWith("lead")
        ? "LEAD"
        : "ADMIN";
      setAnalyst({
        id: `usr_${fallbackRole.toLowerCase()}`,
        email,
        display_name: `${email} (Demo Mode)`,
        role: fallbackRole,
        created_at: new Date().toISOString()
      });
      setBackendConnected(false);
      setStatusBanner(
        `Switched persona to ${email} (${fallbackRole}) — displaying synthetic demo state (start Gateway :8080 for live API)`
      );
    }
  };

  const loadAlerts = useCallback(async () => {
    if (! token) return;
    try {
      const page = await RingWatchApi.listAlerts(
        token,
        statusFilter,
        minScoreFilter
      );
      setAlerts(page.items);
      setBackendConnected(true);
    } catch {
      // keep current/demo alerts
    }
  }, [token, statusFilter, minScoreFilter]);

  const inspectCluster = useCallback(
    async (clusterId: string, nodeCap: number = maxNodes) => {
      setSelectedClusterId(clusterId);
      if (token) {
        try {
          const [det, sub, exp] = await Promise.all([
            RingWatchApi.getClusterDetail(token, clusterId),
            RingWatchApi.getClusterSubgraph(token, clusterId, nodeCap),
            RingWatchApi.getClusterExplanation(token, clusterId)
          ]);
          setClusterDetail(det);
          setSubgraph(sub);
          setExplanation(exp);
          return;
        } catch {
          // fallback to demo state
        }
      }
      setClusterDetail(
        DEMO_CLUSTER_DETAIL[clusterId] ?? {
          ...DEMO_CLUSTER_DETAIL.cl_000001,
          cluster_id: clusterId
        }
      );
      setSubgraph(buildDemoSubgraph(clusterId, nodeCap));
      setExplanation({ ...DEMO_EXPLANATION, cluster_id: clusterId });
    },
    [token, maxNodes]
  );

  const openCaseForAlert = async (alert: AlertItem) => {
    await inspectCluster(alert.cluster_id, maxNodes);
    if (token && alert.case_id) {
      try {
        const c = await RingWatchApi.getCase(token, alert.case_id);
        setActiveCase(c);
        setActiveTab("CASE");
        return;
      } catch {
        // fallback
      }
    }
    setActiveCase({
      ...DEMO_CASE,
      id: alert.case_id || "case_000001",
      alert_id: alert.id,
      cluster_id: alert.cluster_id,
      alert
    });
    setActiveTab("CASE");
  };

  const handleDecision = async (decision: DecisionType) => {
    if (token) {
      try {
        const entitySeeds = clusterDetail.account_ids
          .slice(0, 5)
          .map((a) => `ACCOUNT:${a}`);
        const reasonCodes = explanation.ranked_reasons
          .filter((r) => r.contribution > 0)
          .slice(0, 2)
          .map((r) => r.code);
        const updated = await RingWatchApi.submitDecision(
          token,
          activeCase.id,
          decision,
          decisionNote,
          entitySeeds,
          reasonCodes
        );
        setActiveCase(updated);
        setStatusBanner(
          `Recorded decision ${decision} on ${activeCase.id} and published to rw.cases.decisions`
        );
        await loadAlerts();
        return;
      } catch (err) {
        setStatusBanner(
          `Error submitting decision: ${
            err instanceof Error ? err.message : "unknown"
          }`
        );
      }
    }

    // Demo mode update
    const nextAlertStatus =
      decision === "CONFIRMED_FRAUD"
        ? "CONFIRMED_FRAUD"
        : decision === "DISMISSED"
        ? "DISMISSED"
        : "NEEDS_INFO";
    setActiveCase((prev) => ({
      ...prev,
      status: `CLOSED_${decision}`,
      decisions: [
        {
          id: `dec_${Date.now()}`,
          case_id: prev.id,
          alert_id: prev.alert_id,
          cluster_id: prev.cluster_id,
          analyst_id: analyst.id,
          analyst_email: analyst.email,
          decision,
          note: decisionNote || `Analyst marked ${decision}`,
          entity_ids: clusterDetail.account_ids
            .slice(0, 3)
            .map((a) => `ACCOUNT:${a}`),
          reason_codes: explanation.ranked_reasons
            .slice(0, 2)
            .map((r) => r.code),
          decided_at: new Date().toISOString()
        },
        ...prev.decisions
      ]
    }));
    setAlerts((prev) =>
      prev.map((a) =>
        a.id === activeCase.alert_id ? { ...a, status: nextAlertStatus } : a
      )
    );
    setStatusBanner(
      `Recorded ${decision} on ${activeCase.id} (feedback loop triggered)`
    );
  };

  const handleEntityLookup = async (
    overrideType?: EntityType,
    overrideValue?: string,
    overrideRaw?: boolean
  ) => {
    const t = overrideType ?? searchType;
    const v = overrideValue ?? searchValue;
    const r = overrideRaw ?? searchRaw;
    setSearchType(t);
    setSearchValue(v);
    setSearchRaw(r);
    setActiveTab("ENTITY_SEARCH");

    if (token) {
      try {
        const [neigh, risk] = await Promise.all([
          RingWatchApi.lookupEntity(token, t, v, r),
          RingWatchApi.lookupEntityRisk(token, t, v, r)
        ]);
        setEntityNeighborhood(neigh);
        setEntityRisk(risk);
        return;
      } catch {
        // fallback to demo response
      }
    }

    setEntityNeighborhood({
      entity: {
        id: `${t}:${v}`,
        type: t,
        value: v,
        degree: t === "IP" ? 90 : 9,
        supernode: t === "IP",
        cluster_id: t === "IP" ? null : "cl_000001",
        first_seen: "2026-11-06T12:15:00Z",
        last_seen: "2026-11-06T12:23:00Z"
      },
      containing_cluster_id: t === "IP" ? null : "cl_000001",
      edges: [
        {
          account_id: "farm_acc_00",
          identifier_id: `${t}:${v}`,
          identifier_type: t,
          weight: t === "IP" ? 0.28 : 4.95,
          count: 3,
          strength: t === "IP" ? "SUPPORTING" : "STRONG",
          first_seen: "2026-11-06T12:15:00Z",
          last_seen: "2026-11-06T12:22:00Z"
        },
        {
          account_id: "farm_acc_03",
          identifier_id: `${t}:${v}`,
          identifier_type: t,
          weight: t === "IP" ? 0.28 : 4.95,
          count: 2,
          strength: t === "IP" ? "SUPPORTING" : "STRONG",
          first_seen: "2026-11-06T12:16:00Z",
          last_seen: "2026-11-06T12:23:00Z"
        }
      ],
      neighbors: [
        {
          id: "ACCOUNT:farm_acc_00",
          type: "ACCOUNT",
          value: "farm_acc_00",
          degree: 3,
          supernode: false,
          cluster_id: "cl_000001",
          first_seen: "2026-11-06T12:15:00Z",
          last_seen: "2026-11-06T12:23:00Z"
        },
        {
          id: "ACCOUNT:farm_acc_03",
          type: "ACCOUNT",
          value: "farm_acc_03",
          degree: 3,
          supernode: false,
          cluster_id: "cl_000001",
          first_seen: "2026-11-06T12:16:00Z",
          last_seen: "2026-11-06T12:23:00Z"
        }
      ]
    });
    setEntityRisk({
      entity_id: `${t}:${v}`,
      entity_type: t,
      risk: t === "IP" ? 0.0 : 0.395,
      source: t === "IP" ? "NONE (SUPERNODE_BLOCKED)" : "PROPAGATED_FROM:case_000003",
      hop_depth: 1,
      updated_at: "2026-11-06T12:48:00Z"
    });
  };

  const refreshOpsAndSim = useCallback(async () => {
    if (!token) return;
    try {
      const [gStats, pWeights] = await Promise.all([
        RingWatchApi.getGraphStats(token),
        RingWatchApi.getPatternWeights(token)
      ]);
      setGraphStats(gStats);
      setWeights(pWeights);
      if (analyst.role !== "ANALYST") {
        const [oStats, aLogs] = await Promise.all([
          RingWatchApi.getOpsStats(token),
          RingWatchApi.getAuditLog(token)
        ]);
        setOpsStats(oStats);
        setAuditLogs(aLogs.items);
      }
      const scenPage = await RingWatchApi.listScenarios(token);
      setScenarios(scenPage.items);
    } catch {
      // keep demo stats
    }
  }, [token, analyst.role]);

  useEffect(() => {
    loadAlerts();
    refreshOpsAndSim();
  }, [loadAlerts, refreshOpsAndSim]);

  const filteredAlerts = alerts.filter((a) => {
    if (statusFilter !== "ALL" && a.status !== statusFilter) return false;
    if (a.score < minScoreFilter) return false;
    return true;
  });

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100">
      {/* Top Header */}
      <header className="border-b border-slate-800 bg-slate-900/90 px-6 py-3.5">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-blue-600 font-bold text-white shadow">
              RW
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-base font-bold tracking-tight text-white">
                  RingWatch
                </h1>
                <span className="rounded bg-blue-500/20 px-2 py-0.5 text-[10px] font-semibold text-blue-300">
                  REAL-TIME FRAUD GRAPH PLATFORM
                </span>
                <span
                  className={`rounded px-2 py-0.5 text-[10px] font-medium ${
                    backendConnected
                      ? "bg-emerald-500/20 text-emerald-300"
                      : "bg-amber-500/20 text-amber-300"
                  }`}
                >
                  {backendConnected ? "● Live Gateway (:8080)" : "● Synthetic Demo Mode"}
                </span>
              </div>
              <p className="text-xs text-slate-400">
                Incremental Union-Find Clustering · IDF Edge Weighting ·
                Supernode Control · Bounded Risk Propagation
              </p>
            </div>
          </div>

          {/* Auth & Role Switcher */}
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <select
              value={loginEmail}
              onChange={(e) => {
                setLoginEmail(e.target.value);
                handleLogin(e.target.value);
              }}
              className="rounded-lg border border-slate-700 bg-slate-800 px-2.5 py-1.5 text-xs text-slate-200"
            >
              <option value="analyst@ringwatch.io">
                Priya Sharma (ANALYST)
              </option>
              <option value="lead@ringwatch.io">Rahul Verma (LEAD)</option>
              <option value="admin@ringwatch.io">Yashraj (ADMIN)</option>
            </select>
            <button
              onClick={() => handleLogin()}
              className="rounded-lg bg-blue-600 px-3 py-1.5 font-medium text-white hover:bg-blue-500"
            >
              Authenticate JWT
            </button>
            <span className="rounded border border-slate-700 bg-slate-800/80 px-2.5 py-1 font-mono text-[11px] text-slate-300">
              Role: {analyst.role}
            </span>
          </div>
        </div>
      </header>

      {/* Navigation Tabs */}
      <div className="border-b border-slate-800 bg-slate-900/40 px-6">
        <div className="mx-auto flex max-w-7xl gap-1 overflow-x-auto py-2 text-xs font-medium">
          {(
            [
              { id: "QUEUE", label: `1. Alert Queue (${filteredAlerts.length})` },
              {
                id: "CLUSTER",
                label: `2. Cluster & Graph Explorer (${selectedClusterId})`
              },
              { id: "CASE", label: `3. Case Investigation (${activeCase.id})` },
              { id: "ENTITY_SEARCH", label: "4. Entity Neighborhood Search" },
              { id: "SIMULATOR", label: "5. Simulator & Ground-Truth Eval" },
              { id: "OPS", label: "6. Ops, Weights & Audit Log" }
            ] as { id: ConsoleTab; label: string }[]
          ).map((tab) => (
            <button
              key={tab.id}
              onClick={() => setActiveTab(tab.id)}
              className={`rounded-lg px-3.5 py-2 transition ${
                activeTab === tab.id
                  ? "bg-blue-600 text-white shadow"
                  : "text-slate-400 hover:bg-slate-800 hover:text-slate-200"
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
      </div>

      {statusBanner && (
        <div className="mx-auto mt-3 max-w-7xl px-6">
          <div className="flex items-center justify-between rounded-lg border border-blue-500/30 bg-blue-500/10 px-4 py-2 text-xs text-blue-200">
            <span>{statusBanner}</span>
            <button
              onClick={() => setStatusBanner(null)}
              className="text-blue-300 hover:text-white"
            >
              ✕
            </button>
          </div>
        </div>
      )}

      {/* Main Content */}
      <main className="mx-auto max-w-7xl p-6">
        {/* TAB 1: ALERT QUEUE */}
        {activeTab === "QUEUE" && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-800 bg-slate-900/70 p-4">
              <div>
                <h2 className="text-base font-semibold text-white">
                  Prioritized Fraud Ring Alert Queue
                </h2>
                <p className="text-xs text-slate-400">
                  Ranked by squashed cluster risk score [0, 1]. Click any alert
                  to inspect its evidence subgraph or open its case.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-3 text-xs">
                <select
                  value={statusFilter}
                  onChange={(e) => setStatusFilter(e.target.value)}
                  className="rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-slate-200"
                >
                  <option value="ALL">All Statuses</option>
                  <option value="OPEN">OPEN</option>
                  <option value="IN_REVIEW">IN_REVIEW</option>
                  <option value="CONFIRMED_FRAUD">CONFIRMED_FRAUD</option>
                  <option value="DISMISSED">DISMISSED</option>
                  <option value="NEEDS_INFO">NEEDS_INFO</option>
                </select>
                <label className="flex items-center gap-2 text-slate-300">
                  Min Score: {minScoreFilter.toFixed(2)}
                  <input
                    type="range"
                    min={0}
                    max={0.95}
                    step={0.05}
                    value={minScoreFilter}
                    onChange={(e) => setMinScoreFilter(Number(e.target.value))}
                  />
                </label>
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3">
              {filteredAlerts.map((alert) => (
                <div
                  key={alert.id}
                  className="flex flex-col justify-between gap-4 rounded-xl border border-slate-800 bg-slate-900/80 p-4 hover:border-slate-700 md:flex-row md:items-center"
                >
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <span
                        className={`rounded px-2 py-0.5 text-[11px] font-bold ${
                          alert.priority === "CRITICAL"
                            ? "bg-rose-500/20 text-rose-300 border border-rose-500/40"
                            : alert.priority === "HIGH"
                            ? "bg-amber-500/20 text-amber-300 border border-amber-500/40"
                            : "bg-blue-500/20 text-blue-300 border border-blue-500/40"
                        }`}
                      >
                        {alert.priority} · Score {alert.score.toFixed(4)}
                      </span>
                      <span className="font-mono text-sm font-semibold text-white">
                        Cluster {alert.cluster_id}
                      </span>
                      <span className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300">
                        {alert.account_count} Accounts
                      </span>
                      <span className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-400">
                        Status: {alert.status}
                      </span>
                      {alert.event_to_alert_latency_ms !== undefined && (
                        <span className="text-xs text-emerald-400">
                          ⚡ {alert.event_to_alert_latency_ms} ms detection latency
                        </span>
                      )}
                    </div>

                    <div className="flex flex-wrap gap-2 pt-1">
                      {alert.top_reasons.map((r, i) => (
                        <span
                          key={i}
                          className="rounded-md border border-slate-700/80 bg-slate-950 px-2.5 py-1 text-xs text-slate-300"
                        >
                          <strong className="text-blue-400">
                            +{r.contribution.toFixed(2)}
                          </strong>{" "}
                          {r.description}
                        </span>
                      ))}
                    </div>
                  </div>

                  <div className="flex shrink-0 gap-2 text-xs">
                    <button
                      onClick={async () => {
                        await inspectCluster(alert.cluster_id, maxNodes);
                        setActiveTab("CLUSTER");
                      }}
                      className="rounded-lg border border-slate-700 bg-slate-800 px-3 py-2 font-medium text-slate-200 hover:bg-slate-700"
                    >
                      Explore Graph →
                    </button>
                    <button
                      onClick={() => openCaseForAlert(alert)}
                      className="rounded-lg bg-blue-600 px-3 py-2 font-medium text-white hover:bg-blue-500"
                    >
                      Investigate Case →
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* TAB 2: CLUSTER DETAIL & GRAPH EXPLORER */}
        {activeTab === "CLUSTER" && (
          <div className="space-y-5">
            {/* Cluster KPI Strip */}
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-6">
              {[
                {
                  label: "Cluster ID",
                  value: clusterDetail.cluster_id,
                  sub: `Graph v${clusterDetail.graph_version}`
                },
                {
                  label: "Risk Score",
                  value: explanation.score.toFixed(4),
                  sub: `Threshold ≥ ${explanation.threshold}`
                },
                {
                  label: "Accounts / Members",
                  value: `${clusterDetail.account_count} / ${clusterDetail.size}`,
                  sub: `${clusterDetail.strong_edge_count} strong edges`
                },
                {
                  label: "Shared Devices",
                  value: `${clusterDetail.shared_device_count} of ${clusterDetail.unique_device_count}`,
                  sub: `${(
                    clusterDetail.account_count /
                    Math.max(1, clusterDetail.unique_device_count)
                  ).toFixed(1)} acc/device`
                },
                {
                  label: "Shared Cards",
                  value: `${clusterDetail.shared_card_count} of ${clusterDetail.unique_card_count}`,
                  sub: `₹${clusterDetail.total_payment_amount.toLocaleString()} volume`
                },
                {
                  label: "Chargebacks",
                  value: `${clusterDetail.total_chargebacks} / ${clusterDetail.total_payments}`,
                  sub: `${(
                    (clusterDetail.total_chargebacks /
                      Math.max(1, clusterDetail.total_payments)) *
                    100
                  ).toFixed(1)}% rate`
                }
              ].map((stat, i) => (
                <div
                  key={i}
                  className="rounded-xl border border-slate-800 bg-slate-900/80 p-3.5"
                >
                  <div className="text-[11px] text-slate-400">{stat.label}</div>
                  <div className="mt-1 text-lg font-bold text-white">
                    {stat.value}
                  </div>
                  <div className="text-[11px] text-slate-500">{stat.sub}</div>
                </div>
              ))}
            </div>

            <GraphExplorer
              subgraph={subgraph}
              maxNodes={maxNodes}
              onChangeMaxNodes={(nextCap) => {
                setMaxNodes(nextCap);
                inspectCluster(selectedClusterId, nextCap);
              }}
              onInspectEntity={(type, val) =>
                handleEntityLookup(type, val, false)
              }
            />

            {/* Ranked Reasons & Score History */}
            <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
              <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4 lg:col-span-2">
                <h3 className="mb-3 text-sm font-semibold text-white">
                  Ranked Explainability Breakdown (Proportional Contributions Sum
                  to {explanation.score.toFixed(4)})
                </h3>
                <div className="space-y-2.5">
                  {explanation.ranked_reasons.map((r) => (
                    <div
                      key={r.code}
                      className="rounded-lg border border-slate-800 bg-slate-950/70 p-2.5 text-xs"
                    >
                      <div className="flex items-center justify-between">
                        <div className="flex items-center gap-2">
                          <span className="rounded bg-blue-500/20 px-1.5 py-0.5 font-mono text-[10px] text-blue-300">
                            {r.code}
                          </span>
                          <span className="font-medium text-slate-200">
                            {r.description}
                          </span>
                        </div>
                        <span className="font-mono font-bold text-emerald-400">
                          +{r.contribution.toFixed(4)}
                        </span>
                      </div>
                      <div className="mt-1.5 flex items-center gap-3 text-[11px] text-slate-400">
                        <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-800">
                          <div
                            className="h-full bg-blue-500"
                            style={{
                              width: `${Math.min(
                                100,
                                (r.contribution / Math.max(0.01, explanation.score)) *
                                  100
                              )}%`
                            }}
                          />
                        </div>
                        <span>
                          feature={r.feature_value.toFixed(2)} · weight=
                          {r.effective_weight.toFixed(2)} (×
                          {r.multiplier.toFixed(2)})
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
                <h3 className="mb-3 text-sm font-semibold text-white">
                  Cluster Score History
                </h3>
                <div className="space-y-2.5 text-xs">
                  {explanation.score_history.map((pt) => (
                    <div
                      key={pt.score_id}
                      className="flex items-center justify-between rounded-lg border border-slate-800 bg-slate-950 p-3"
                    >
                      <div>
                        <div className="font-semibold text-slate-200">
                          Graph v{pt.graph_version} ({pt.account_count} accounts)
                        </div>
                        <div className="text-[11px] text-slate-500">
                          {pt.computed_at}
                        </div>
                      </div>
                      <div className="text-right">
                        <div className="font-mono text-sm font-bold text-blue-400">
                          {pt.score.toFixed(4)}
                        </div>
                        <div className="text-[10px] text-emerald-400">
                          {pt.alert_raised ? "ALERTED" : "BELOW THRESHOLD"}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* TAB 3: CASE INVESTIGATION & ANALYST FEEDBACK */}
        {activeTab === "CASE" && (
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
            <div className="space-y-4 rounded-xl border border-slate-800 bg-slate-900/80 p-5 lg:col-span-2">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-800 pb-3">
                <div>
                  <h2 className="text-base font-semibold text-white">
                    Case {activeCase.id} · Cluster {activeCase.cluster_id}
                  </h2>
                  <p className="text-xs text-slate-400">
                    Status: <strong className="text-white">{activeCase.status}</strong>{" "}
                    · Assignee:{" "}
                    <strong className="text-blue-300">
                      {activeCase.assignee || "Unassigned"}
                    </strong>
                  </p>
                </div>
                <div className="flex items-center gap-2 text-xs">
                  <input
                    type="text"
                    value={assigneeInput}
                    onChange={(e) => setAssigneeInput(e.target.value)}
                    className="rounded-lg border border-slate-700 bg-slate-800 px-2.5 py-1 text-slate-200"
                  />
                  <button
                    onClick={async () => {
                      if (token) {
                        try {
                          const c = await RingWatchApi.assignCase(
                            token,
                            activeCase.id,
                            assigneeInput
                          );
                          setActiveCase(c);
                          setStatusBanner(`Assigned ${activeCase.id} to ${assigneeInput}`);
                          return;
                        } catch (e) {
                          setStatusBanner(
                            e instanceof Error ? e.message : "Assignment failed"
                          );
                          return;
                        }
                      }
                      setActiveCase((p) => ({
                        ...p,
                        assignee: assigneeInput,
                        status: "IN_REVIEW"
                      }));
                      setStatusBanner(`Assigned ${activeCase.id} to ${assigneeInput}`);
                    }}
                    className="rounded-lg border border-slate-700 bg-slate-800 px-3 py-1 font-medium hover:bg-slate-700"
                  >
                    Assign
                  </button>
                </div>
              </div>

              <div>
                <label className="mb-1.5 block text-xs font-medium text-slate-300">
                  Analyst Investigation Note (recorded in append-only audit log)
                </label>
                <textarea
                  rows={3}
                  value={decisionNote}
                  onChange={(e) => setDecisionNote(e.target.value)}
                  placeholder="Document shared device/card evidence, chargeback linkage, or why pattern is benign..."
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 p-3 text-xs text-slate-200"
                />
              </div>

              <div className="flex flex-wrap gap-3 pt-1 text-xs">
                <button
                  onClick={() => handleDecision("CONFIRMED_FRAUD")}
                  className="rounded-lg bg-rose-600 px-4 py-2 font-semibold text-white hover:bg-rose-500"
                >
                  ✓ Confirm Fraud Ring (Propagate Risk ≤ 3 Hops)
                </button>
                <button
                  onClick={() => handleDecision("DISMISSED")}
                  className="rounded-lg bg-emerald-600 px-4 py-2 font-semibold text-white hover:bg-emerald-500"
                >
                  ✕ Dismiss False Positive (Down-Weight Pattern)
                </button>
                <button
                  onClick={() => handleDecision("NEEDS_INFO")}
                  className="rounded-lg border border-amber-500/50 bg-amber-500/20 px-4 py-2 font-semibold text-amber-200 hover:bg-amber-500/30"
                >
                  ? Request Additional Info
                </button>
              </div>
            </div>

            <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
              <h3 className="mb-3 text-sm font-semibold text-white">
                Case Decision History
              </h3>
              {activeCase.decisions.length === 0 ? (
                <p className="text-xs text-slate-500">
                  No analyst decisions recorded for this case yet.
                </p>
              ) : (
                <div className="space-y-2.5 text-xs">
                  {activeCase.decisions.map((d) => (
                    <div
                      key={d.id}
                      className="rounded-lg border border-slate-800 bg-slate-950 p-3"
                    >
                      <div className="flex justify-between font-semibold">
                        <span className="text-blue-400">{d.decision}</span>
                        <span className="text-slate-400">{d.analyst_email}</span>
                      </div>
                      <p className="mt-1 text-slate-300">{d.note}</p>
                      <div className="mt-1 text-[10px] text-slate-500">
                        {d.decided_at}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {/* TAB 4: ENTITY NEIGHBORHOOD SEARCH */}
        {activeTab === "ENTITY_SEARCH" && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-800 bg-slate-900/80 p-4 text-xs">
              <div>
                <label className="mb-1 block text-slate-400">Entity Type</label>
                <select
                  value={searchType}
                  onChange={(e) => setSearchType(e.target.value as EntityType)}
                  className="rounded-lg border border-slate-700 bg-slate-800 px-3 py-2 text-slate-200"
                >
                  <option value="DEVICE">DEVICE</option>
                  <option value="CARD">CARD</option>
                  <option value="IP">IP</option>
                  <option value="PHONE">PHONE</option>
                  <option value="EMAIL">EMAIL</option>
                  <option value="ACCOUNT">ACCOUNT</option>
                </select>
              </div>
              <div className="flex-1">
                <label className="mb-1 block text-slate-400">
                  Identifier (Raw value or 64-char HMAC-SHA256 hash)
                </label>
                <input
                  type="text"
                  value={searchValue}
                  onChange={(e) => setSearchValue(e.target.value)}
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 font-mono text-slate-200"
                />
              </div>
              <label className="flex items-center gap-1.5 pb-2 text-slate-300">
                <input
                  type="checkbox"
                  checked={searchRaw}
                  onChange={(e) => setSearchRaw(e.target.checked)}
                />
                Hash Raw Input (HMAC-SHA256)
              </label>
              <button
                onClick={() => handleEntityLookup()}
                className="rounded-lg bg-blue-600 px-4 py-2 font-semibold text-white hover:bg-blue-500"
              >
                Lookup Entity
              </button>
            </div>

            {entityNeighborhood && (
              <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
                <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4 text-xs">
                  <h3 className="mb-2 text-sm font-semibold text-white">
                    Entity Node & Propagated Risk
                  </h3>
                  <div className="space-y-2 text-slate-300">
                    <div>
                      Canonical ID:{" "}
                      <span className="font-mono text-blue-300">
                        {entityNeighborhood.entity.id}
                      </span>
                    </div>
                    <div>
                      Degree:{" "}
                      <strong>{entityNeighborhood.entity.degree}</strong> ·
                      Supernode:{" "}
                      <strong>
                        {entityNeighborhood.entity.supernode ? "YES" : "NO"}
                      </strong>
                    </div>
                    <div>
                      Containing Cluster:{" "}
                      <strong>
                        {entityNeighborhood.containing_cluster_id ||
                          "None (Isolated / Supernode)"}
                      </strong>
                    </div>
                    {entityRisk && (
                      <div className="mt-2 rounded-lg border border-slate-800 bg-slate-950 p-3">
                        <div>
                          Propagated Risk Score:{" "}
                          <strong className="text-rose-400">
                            {entityRisk.risk.toFixed(4)}
                          </strong>
                        </div>
                        <div>Source: {entityRisk.source}</div>
                      </div>
                    )}
                  </div>
                </div>

                <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4 text-xs">
                  <h3 className="mb-2 text-sm font-semibold text-white">
                    1-Hop Connected Neighbors (
                    {entityNeighborhood.neighbors.length})
                  </h3>
                  <div className="space-y-1.5">
                    {entityNeighborhood.neighbors.map((n) => (
                      <div
                        key={n.id}
                        className="flex items-center justify-between rounded border border-slate-800 bg-slate-950 px-3 py-2"
                      >
                        <span className="font-mono text-slate-200">{n.id}</span>
                        <span className="text-slate-400">
                          degree={n.degree} · cluster={n.cluster_id || "none"}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            )}
          </div>
        )}

        {/* TAB 5: SIMULATOR & GROUND-TRUTH EVALUATION */}
        {activeTab === "SIMULATOR" && (
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
            <div className="space-y-4 rounded-xl border border-slate-800 bg-slate-900/80 p-5 text-xs">
              <h2 className="text-base font-semibold text-white">
                Seeded Synthetic Traffic & Fraud Ring Simulator
              </h2>
              <p className="text-slate-400">
                Generates normal users, hard negatives (families, campus/office
                Wi-Fi, shared household phones, device replacements), and
                injected fraud rings with recorded ground truth.
              </p>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="mb-1 block text-slate-400">PRNG Seed</label>
                  <input
                    type="number"
                    value={simSeed}
                    onChange={(e) => setSimSeed(Number(e.target.value))}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-slate-200"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-slate-400">
                    Injected Ring Pattern
                  </label>
                  <select
                    value={simPattern}
                    onChange={(e) =>
                      setSimPattern(e.target.value as FraudPattern)
                    }
                    className="w-full rounded-lg border border-slate-700 bg-slate-800 px-3 py-2 text-slate-200"
                  >
                    <option value="ACCOUNT_FARM">ACCOUNT_FARM</option>
                    <option value="CARD_TESTING">CARD_TESTING</option>
                    <option value="MULE_NETWORK">MULE_NETWORK</option>
                    <option value="SLOW_BURN_RING">SLOW_BURN_RING</option>
                  </select>
                </div>
                <div>
                  <label className="mb-1 block text-slate-400">
                    Ring Account Size
                  </label>
                  <input
                    type="number"
                    value={simRingSize}
                    onChange={(e) => setSimRingSize(Number(e.target.value))}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-slate-200"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-slate-400">
                    Target Events / Sec
                  </label>
                  <input
                    type="number"
                    value={simEps}
                    onChange={(e) => setSimEps(Number(e.target.value))}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-slate-200"
                  />
                </div>
              </div>

              <button
                onClick={async () => {
                  if (token) {
                    try {
                      const s = await RingWatchApi.startScenario(
                        token,
                        simSeed,
                        simPattern,
                        simRingSize,
                        simEps
                      );
                      setScenarios((prev) => [s, ...prev]);
                      setStatusBanner(
                        `Started scenario ${s.id} (seed=${s.seed}, planned=${s.total_events_planned} events)`
                      );
                      return;
                    } catch (err) {
                      setStatusBanner(
                        err instanceof Error ? err.message : "Failed to start"
                      );
                      return;
                    }
                  }
                  setStatusBanner(
                    `Simulated scenario seed=${simSeed} (${simPattern}, ${simRingSize} accounts)`
                  );
                }}
                className="w-full rounded-lg bg-blue-600 py-2.5 font-semibold text-white hover:bg-blue-500"
              >
                ▶ Start Seeded Traffic Scenario
              </button>
            </div>

            <div className="space-y-4 rounded-xl border border-slate-800 bg-slate-900/80 p-5 text-xs">
              <h2 className="text-base font-semibold text-white">
                Ground-Truth Detection Evaluation (Synthetic Data)
              </h2>
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                {[
                  {
                    label: "Ring Recall",
                    value: `${(evaluation.ring_recall * 100).toFixed(1)}%`,
                    sub: `${evaluation.detected_ring_count}/${evaluation.injected_ring_count} rings`
                  },
                  {
                    label: "Account Precision",
                    value: `${(evaluation.account_precision * 100).toFixed(1)}%`,
                    sub: `${evaluation.true_positive_accounts} TP / ${evaluation.false_positive_accounts} FP`
                  },
                  {
                    label: "Account Recall",
                    value: `${(evaluation.account_recall * 100).toFixed(1)}%`,
                    sub: `F1 = ${(evaluation.account_f1 * 100).toFixed(1)}%`
                  },
                  {
                    label: "Hard-Negative FPR",
                    value: `${(
                      evaluation.hard_negative_false_positive_rate * 100
                    ).toFixed(2)}%`,
                    sub: `${evaluation.hard_negative_flagged_accounts}/${evaluation.hard_negative_total_accounts} flagged`
                  },
                  {
                    label: "Scenario Seed",
                    value: `${evaluation.seed}`,
                    sub: evaluation.scenario_id
                  }
                ].map((m, i) => (
                  <div
                    key={i}
                    className="rounded-lg border border-slate-800 bg-slate-950 p-3"
                  >
                    <div className="text-slate-400">{m.label}</div>
                    <div className="mt-1 text-base font-bold text-emerald-400">
                      {m.value}
                    </div>
                    <div className="text-[10px] text-slate-500">{m.sub}</div>
                  </div>
                ))}
              </div>
              {scenarios.length > 0 && (
                <div className="text-[11px] text-slate-400">
                  Recent scenarios:{" "}
                  {scenarios.map((s) => `${s.id} (${s.status})`).join(", ")}
                </div>
              )}
            </div>
          </div>
        )}

        {/* TAB 6: OPS, WEIGHTS & AUDIT LOG */}
        {activeTab === "OPS" && (
          <div className="space-y-5 text-xs">
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-6">
              {[
                {
                  label: "Graph Nodes / Edges",
                  value: `${graphStats.node_count} / ${graphStats.edge_count}`,
                  sub: `${graphStats.supernode_count} supernodes`
                },
                {
                  label: "Events Processed",
                  value: `${graphStats.events_processed}`,
                  sub: `${graphStats.duplicate_events} deduped`
                },
                {
                  label: "Cluster Outbox Lag",
                  value: `${graphStats.pending_outbox_count}`,
                  sub: `${graphStats.published_cluster_changes} published`
                },
                {
                  label: "p95 Alert Latency",
                  value: `${opsStats.p95_event_to_alert_latency_ms} ms`,
                  sub: `avg ${opsStats.avg_event_to_alert_latency_ms} ms`
                },
                {
                  label: "Open / Closed Cases",
                  value: `${opsStats.open_cases} / ${opsStats.closed_cases}`,
                  sub: `${opsStats.total_decisions} decisions`
                },
                {
                  label: "Audit Log Entries",
                  value: `${opsStats.audit_log_entries}`,
                  sub: "Append-only"
                }
              ].map((s, i) => (
                <div
                  key={i}
                  className="rounded-xl border border-slate-800 bg-slate-900/80 p-3.5"
                >
                  <div className="text-[11px] text-slate-400">{s.label}</div>
                  <div className="mt-1 text-base font-bold text-white">
                    {s.value}
                  </div>
                  <div className="text-[10px] text-slate-500">{s.sub}</div>
                </div>
              ))}
            </div>

            <div className="flex flex-wrap gap-3">
              <button
                onClick={async () => {
                  if (token) {
                    try {
                      await RingWatchApi.createSnapshot(token);
                      setStatusBanner("Exported S3/local graph snapshot + Kafka offset");
                      return;
                    } catch {
                      // ignore
                    }
                  }
                  setStatusBanner("Triggered point-in-time graph snapshot export");
                }}
                className="rounded-lg bg-blue-600 px-3.5 py-2 font-medium text-white hover:bg-blue-500"
              >
                Export Graph Snapshot (S3 + Offset)
              </button>
              <button
                onClick={async () => {
                  if (token) {
                    try {
                      await RingWatchApi.triggerRebuild(token);
                      setStatusBanner("Completed active-edge connected-components rebuild");
                      return;
                    } catch {
                      // ignore
                    }
                  }
                  setStatusBanner("Completed 30-day edge-expiry connected-components rebuild");
                }}
                className="rounded-lg border border-slate-700 bg-slate-800 px-3.5 py-2 font-medium text-slate-200 hover:bg-slate-700"
              >
                Trigger Expiry Rebuild
              </button>
            </div>

            <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
              <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
                <h3 className="mb-3 text-sm font-semibold text-white">
                  Active Scoring Weights & Dismissal Multipliers
                </h3>
                <div className="space-y-2">
                  {weights.map((w) => (
                    <div
                      key={w.reason_code}
                      className="flex items-center justify-between rounded border border-slate-800 bg-slate-950 px-3 py-2"
                    >
                      <span className="font-mono text-slate-200">
                        {w.reason_code}
                      </span>
                      <span className="text-slate-400">
                        base={w.base_weight.toFixed(2)} · mult=
                        {w.multiplier.toFixed(2)} · eff=
                        <strong className="text-blue-400">
                          {w.effective_weight.toFixed(2)}
                        </strong>{" "}
                        ({w.dismissal_count} dismissals)
                      </span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
                <h3 className="mb-3 text-sm font-semibold text-white">
                  Append-Only Audit Log
                </h3>
                <div className="space-y-2">
                  {auditLogs.map((log) => (
                    <div
                      key={log.id}
                      className="rounded border border-slate-800 bg-slate-950 p-2.5"
                    >
                      <div className="flex justify-between">
                        <span className="font-semibold text-emerald-400">
                          {log.action}
                        </span>
                        <span className="text-slate-400">
                          {log.actor} ({log.actor_role}) → {log.target}
                        </span>
                      </div>
                      <div className="mt-1 text-[10px] text-slate-500">
                        {log.at}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}

