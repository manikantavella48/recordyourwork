import { apiRequest } from "./api.js";

export function listManagedUsers({ role = "", departmentId = "", status = "", q = "", page = 0, size = 50 } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (role) params.set("role", role);
  if (departmentId !== "" && departmentId != null) params.set("departmentId", String(departmentId));
  if (status) params.set("status", status);
  if (q) params.set("q", q);
  return apiRequest(`/api/users?${params.toString()}`);
}

export function getManagedUser(userId) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}`);
}

export function getUserDepartmentHistory(userId) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}/department-history`);
}

export function createManagedUser(payload) {
  return apiRequest("/api/users", { method: "POST", body: payload });
}

export function updateManagedUser(userId, payload) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}`, { method: "PUT", body: payload });
}

export function deleteManagedUser(userId) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}`, { method: "DELETE" });
}

export function transferUserDepartment(userId, payload) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}/department`, {
    method: "PUT",
    body: payload
  });
}

export function updateManagedUserStatus(userId, status) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}/status`, {
    method: "PUT",
    body: { status }
  });
}

export function resetManagedUserPassword(userId, newPassword) {
  return apiRequest(`/api/users/${encodeURIComponent(userId)}/reset-password`, {
    method: "POST",
    body: { newPassword }
  });
}
