"use client";

import React, { useMemo, useState } from "react";
import { EntityType, SubgraphNode, SubgraphResponse } from "@/types/ringwatch";

const NODE_COLORS: Record<EntityType, { fill: string; stroke: string; badge: string }> = {
  ACCOUNT: { fill: "#2563eb", stroke: "#93c5fd", badge: "bg-blue-500/20 text-blue-300 border-blue-500/40" },
  DEVICE: { fill: "#d97706", stroke: "#fcd34d", badge: "bg-amber-500/20 text-amber-300 border-amber-500/40" },
  CARD: { fill: "#e11d48", stroke: "#fda4af", badge: "bg-rose-500/20 text-rose-300 border-rose-500/40" },
  IP: { fill: "#7c3aed", stroke: "#c4b5fd", badge: "bg-violet-500/20 text-violet-300 border-violet-500/40" },
  PHONE: { fill: "#059669", stroke: "#6ee7b7", badge: "bg-emerald-500/20 text-emerald-300 border-emerald-500/40" },
  EMAIL: { fill: "#0891b2", stroke: "#67e8f9", badge: "bg-cyan-500/20 text-cyan-300 border-cyan-500/40" },
  ADDRESS: { fill: "#4f46e5", stroke: "#a5b4fc", badge: "bg-indigo-500/20 text-indigo-300 border-indigo-500/40" }
};

interface GraphExplorerProps {
  subgraph: SubgraphResponse;
  maxNodes: number;
  onChangeMaxNodes: (maxNodes: number) => void;
  onInspectEntity?: (type: EntityType, value: string) => void;
}

export function GraphExplorer({
  subgraph,
  maxNodes,
  onChangeMaxNodes,
  onInspectEntity
}: GraphExplorerProps) {
  const [selectedNode, setSelectedNode] = useState<SubgraphNode | null>(
    subgraph.nodes[0] ?? null
  );
  const [zoom, setZoom] = useState<number>(1.0);
  const [showSupportingEdges, setShowSupportingEdges] = useState<boolean>(true);

  const positioned = useMemo(() => {
    const width = 840;
    const height = 500;
    const cx = width / 2;
    const cy = height / 2;

    const hubs = subgraph.nodes.filter((n) => n.type !== "ACCOUNT" && !n.supernode);
    const supernodes = subgraph.nodes.filter((n) => n.supernode);
    const accounts = subgraph.nodes.filter((n) => n.type === "ACCOUNT");

    const coords = new Map<string, { x: number; y: number }>();

    // Inner ring: shared strong identifier hubs (devices, cards, phones)
    hubs.forEach((node, idx) => {
      const angle = (2 * Math.PI * idx) / Math.max(1, hubs.length);
      const r = hubs.length === 1 ? 0 : 95;
      coords.set(node.id, {
        x: cx + r * Math.cos(angle),
        y: cy + r * Math.sin(angle)
      });
    });

    // Middle/outer concentric rings: cluster accounts
    accounts.forEach((node, idx) => {
      const angle = (2 * Math.PI * idx) / Math.max(1, accounts.length);
      const ringRadius = idx % 2 === 0 ? 195 : 225;
      coords.set(node.id, {
        x: cx + ringRadius * Math.cos(angle),
        y: cy + ringRadius * Math.sin(angle)
      });
    });

    // Corner context position for supernodes (e.g. Campus Wi-Fi IP)
    supernodes.forEach((node, idx) => {
      coords.set(node.id, {
        x: width - 95,
        y: 65 + idx * 80
      });
    });

    return { coords, width, height };
  }, [subgraph]);

  const visibleEdges = useMemo(() => {
    return subgraph.edges.filter(
      (e) => showSupportingEdges || e.strength === "STRONG"
    );
  }, [subgraph.edges, showSupportingEdges]);

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-slate-100">
            Evidence Subgraph Explorer ({subgraph.nodes.length} of{" "}
            {subgraph.total_cluster_nodes} vertices)
          </h3>
          <p className="text-xs text-slate-400">
            Solid lines = Strong merge edges (weight ≥ 1.50). Dashed lines =
            Supporting context (including degree-capped supernodes).
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <label className="flex items-center gap-1.5 text-slate-300">
            <input
              type="checkbox"
              checked={showSupportingEdges}
              onChange={(e) => setShowSupportingEdges(e.target.checked)}
              className="rounded border-slate-700 bg-slate-800"
            />
            Show Supernode / Supporting Context
          </label>

          <select
            value={maxNodes}
            onChange={(e) => onChangeMaxNodes(Number(e.target.value))}
            className="rounded-lg border border-slate-700 bg-slate-800 px-2.5 py-1 text-xs text-slate-200"
          >
            <option value={15}>Cap: 15 nodes</option>
            <option value={35}>Cap: 35 nodes</option>
            <option value={120}>Cap: 120 nodes (Default)</option>
            <option value={250}>Cap: 250 nodes (Expand)</option>
          </select>

          <button
            onClick={() => setZoom((z) => Math.max(0.6, +(z - 0.15).toFixed(2)))}
            className="rounded border border-slate-700 bg-slate-800 px-2 py-1 text-slate-200 hover:bg-slate-700"
          >
            −
          </button>
          <span className="text-slate-400">{Math.round(zoom * 100)}%</span>
          <button
            onClick={() => setZoom((z) => Math.min(1.6, +(z + 0.15).toFixed(2)))}
            className="rounded border border-slate-700 bg-slate-800 px-2 py-1 text-slate-200 hover:bg-slate-700"
          >
            +
          </button>
        </div>
      </div>

      {subgraph.truncated && (
        <div className="mb-3 flex items-center justify-between rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-1.5 text-xs text-amber-200">
          <span>
            Subgraph capped at {subgraph.max_nodes_applied} highest-priority
            vertices ({subgraph.total_cluster_nodes} total in neighborhood).
          </span>
          <button
            onClick={() => onChangeMaxNodes(250)}
            className="font-semibold underline hover:text-amber-100"
          >
            Expand View →
          </button>
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-4">
        <div className=" overflow-hidden rounded-lg border border-slate-800 bg-slate-950 lg:col-span-3">
          <svg
            viewBox={`0 0 ${positioned.width} ${positioned.height}`}
            className="h-[440px] w-full select-none"
          >
            <g
              transform={`translate(${(positioned.width * (1 - zoom)) / 2}, ${
                (positioned.height * (1 - zoom)) / 2
              }) scale(${zoom})`}
            >
              {visibleEdges.map((edge, idx) => {
                const src = positioned.coords.get(edge.source);
                const dst = positioned.coords.get(edge.target);
                if (!src || !dst) return null;
                const isStrong = edge.strength === "STRONG";
                const isHighlighted =
                  selectedNode &&
                  (selectedNode.id === edge.source ||
                    selectedNode.id === edge.target);
                return (
                  <line
                    key={`${edge.source}-${edge.target}-${idx}`}
                    x1={src.x}
                    y1={src.y}
                    x2={dst.x}
                    y2={dst.y}
                    stroke={
                      isHighlighted
                        ? "#38bdf8"
                        : isStrong
                        ? "#64748b"
                        : "#a855f7"
                    }
                    strokeOpacity={isHighlighted ? 0.95 : isStrong ? 0.55 : 0.4}
                    strokeWidth={
                      isStrong
                        ? Math.max(1.5, Math.min(4.0, edge.weight * 0.65))
                        : 1.2
                    }
                    strokeDasharray={isStrong ? undefined : "5,4"}
                  />
                );
              })}

              {subgraph.nodes.map((node) => {
                const pos = positioned.coords.get(node.id);
                if (!pos) return null;
                const palette = NODE_COLORS[node.type] ?? NODE_COLORS.ACCOUNT;
                const isSelected = selectedNode?.id === node.id;
                const radius = node.supernode
                  ? 18
                  : node.type === "ACCOUNT"
                  ? 11
                  : 15;

                return (
                  <g
                    key={node.id}
                    transform={`translate(${pos.x}, ${pos.y})`}
                    onClick={() => setSelectedNode(node)}
                    className="cursor-pointer"
                  >
                    {node.supernode && (
                      <circle
                        r={radius + 6}
                        fill="none"
                        stroke="#c084fc"
                        strokeWidth={2}
                        strokeDasharray="3,3"
                      />
                    )}
                    <circle
                      r={radius}
                      fill={palette.fill}
                      stroke={isSelected ? "#ffffff" : palette.stroke}
                      strokeWidth={isSelected ? 3 : 1.5}
                    />
                    <text
                      y={radius + 12}
                      textAnchor="middle"
                      fill="#cbd5e1"
                      fontSize="9.5"
                      fontWeight={node.type !== "ACCOUNT" ? "600" : "400"}
                    >
                      {node.label}
                    </text>
                  </g>
                );
              })}
            </g>
          </svg>
        </div>

        <div className="flex flex-col justify-between rounded-lg border border-slate-800 bg-slate-950/90 p-3.5 text-xs">
          {selectedNode ? (
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <span className="font-semibold text-slate-200">
                  Selected Vertex
                </span>
                <span
                  className={`rounded border px-2 py-0.5 text-[10px] font-semibold ${
                    NODE_COLORS[selectedNode.type].badge
                  }`}
                >
                  {selectedNode.type}
                </span>
              </div>

              <div className="break-all rounded bg-slate-900 p-2 font-mono text-[11px] text-slate-300">
                {selectedNode.id}
              </div>

              <div className="space-y-1 text-slate-400">
                <div className="flex justify-between">
                  <span>Global Degree:</span>
                  <span className="font-semibold text-slate-200">
                    {selectedNode.degree} accounts
                  </span>
                </div>
                <div className="flex justify-between">
                  <span>Supernode Cap:</span>
                  <span
                    className={
                      selectedNode.supernode
                        ? "font-semibold text-purple-400"
                        : "text-emerald-400"
                    }
                  >
                    {selectedNode.supernode
                      ? "YES (Merge Blocked)"
                      : "No (Eligible)"}
                  </span>
                </div>
                <div className="flex justify-between">
                  <span>Core Cluster Member:</span>
                  <span className="text-slate-200">
                    {selectedNode.in_core_cluster ? "Yes" : "Context Only"}
                  </span>
                </div>
              </div>

              {onInspectEntity && (
                <button
                  onClick={() =>
                    onInspectEntity(selectedNode.type, selectedNode.value)
                  }
                  className="w-full rounded-lg bg-blue-600/90 px-3 py-1.5 text-xs font-medium text-white hover:bg-blue-500"
                >
                  Inspect Full 1-Hop Neighborhood →
                </button>
              )}
            </div>
          ) : (
            <p className="text-slate-500">Click any node to inspect details.</p>
          )}

          <div className="mt-4 border-t border-slate-800 pt-3">
            <div className="mb-1.5 font-semibold text-slate-400">Legend</div>
            <div className="grid grid-cols-2 gap-1.5 text-[11px]">
              {(["ACCOUNT", "DEVICE", "CARD", "IP", "PHONE", "EMAIL"] as EntityType[]).map(
                (t) => (
                  <div key={t} className="flex items-center gap-1.5">
                    <span
                      className="inline-block h-2.5 w-2.5 rounded-full"
                      style={{ backgroundColor: NODE_COLORS[t].fill }}
                    />
                    <span className="text-slate-300">{t}</span>
                  </div>
                )
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

