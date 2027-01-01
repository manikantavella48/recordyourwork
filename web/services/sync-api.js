import { apiRequest } from "./api.js";

export function pushSyncOperations(operations) {
  return apiRequest("/api/sync/push", {
    method: "POST",
    body: { operations }
  });
}

export function pullSyncChanges(sinceIso) {
  const query = sinceIso ? `?since=${encodeURIComponent(sinceIso)}` : "";
  return apiRequest(`/api/sync/pull${query}`);
}
