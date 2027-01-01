import { apiRequest } from "./api.js";

export function fetchAdminOverview() {
  return apiRequest("/api/admin/overview");
}

export function fetchAdminUsers() {
  return apiRequest("/api/admin/users");
}

export function updateAdminUserStatus(userId, status) {
  return apiRequest(`/api/admin/users/${encodeURIComponent(userId)}/status`, {
    method: "PATCH",
    body: { status }
  });
}

export function fetchAuditLogs(page = 0, size = 25) {
  return apiRequest(`/api/admin/audit-logs?page=${page}&size=${size}`);
}
