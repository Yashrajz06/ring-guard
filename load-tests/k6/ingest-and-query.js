import http from "k6/http";
import { check, sleep } from "k6";

/**
 * RingWatch k6 load and latency test (spec §14, §16).
 *
 * Run against local stack:
 *   k6 run -e BASE_URL=http://localhost:8081 -e GRAPH_URL=http://localhost:8082 load-tests/k6/ingest-and-query.js
 */
export const options = {
  scenarios: {
    steady_and_burst_ingestion: {
      executor: "ramping-arrival-rate",
      startRate: 50,
      timeUnit: "1s",
      preAllocatedVUs: 20,
      maxVUs: 100,
      stages: [
        { target: 150, duration: "20s" }, // steady background load
        { target: 400, duration: "15s" }, // burst ring injection
        { target: 100, duration: "15s" }  // cool-down
      ],
      exec: "ingestTraffic"
    },
    concurrent_subgraph_queries: {
      executor: "constant-vus",
      vus: 5,
      duration: "50s",
      exec: "queryGraph"
    }
  },
  thresholds: {
    "http_req_duration{scenario:steady_and_burst_ingestion}": ["p(95)<50", "p(99)<120"],
    "http_req_duration{scenario:concurrent_subgraph_queries}": ["p(95)<80"],
    http_req_failed: ["rate<0.01"]
  }
};

const INGEST_URL = __ENV.BASE_URL || "http://localhost:8081";
const GRAPH_URL = __ENV.GRAPH_URL || "http://localhost:8082";

export function ingestTraffic() {
  const isRingAccount = __ITER % 10 === 0;
  const eventId = `evt_k6_${__VU}_${__ITER}`;
  const accountId = isRingAccount
    ? `k6_farm_acc_${__ITER % 25}`
    : `k6_norm_acc_${__VU}_${__ITER}`;
  const device = isRingAccount
    ? `k6_farm_dev_${__ITER % 3}`
    : `k6_norm_dev_${__VU}_${__ITER}`;
  const card = isRingAccount
    ? `k6_farm_card_${__ITER % 2}`
    : `k6_norm_card_${__VU}_${__ITER}`;

  const payload = JSON.stringify({
    event_id: eventId,
    type: "payment.succeeded",
    occurred_at: new Date().toISOString(),
    account_id: accountId,
    identifiers: {
      device: device,
      card: card,
      ip: isRingAccount ? "198.51.100.42" : `192.0.2.${(__ITER % 200) + 1}`
    },
    amount: 1250.0,
    currency: "INR"
  });

  const headers = {
    "Content-Type": "application/json",
    "Idempotency-Key": eventId,
    "X-Correlation-Id": `k6-${eventId}`
  };

  const res = http.post(`${INGEST_URL}/v1/events`, payload, { headers });
  check(res, {
    "ingest returned 202 Accepted": (r) => r.status === 202
  });

  // Exercise duplicate idempotency on 5% of requests
  if (__ITER % 20 === 0) {
    const dupRes = http.post(`${INGEST_URL}/v1/events`, payload, { headers });
    check(dupRes, {
      "duplicate returned 202 with duplicate=true": (r) =>
        r.status === 202 && r.json("duplicate") === true
    });
  }
}

export function queryGraph() {
  const listRes = http.get(`${GRAPH_URL}/v1/clusters?page=0&size=5`);
  check(listRes, {
    "clusters list returned 200": (r) => r.status === 200
  });

  const items = listRes.json("items");
  if (items && items.length > 0) {
    const clusterId = items[0].cluster_id;
    const subRes = http.get(
      `${GRAPH_URL}/v1/clusters/${clusterId}/graph?maxNodes=120`
    );
    check(subRes, {
      "subgraph query returned 200 and respected node cap": (r) =>
        r.status === 200 && r.json("nodes").length <= 120
    });
  }
  sleep(0.2);
}

