import { apiRequest } from "./api.js";

export function listDepartments() {
  return apiRequest("/api/departments");
}

export function getDepartment(departmentId) {
  return apiRequest(`/api/departments/${encodeURIComponent(departmentId)}`);
}

export function getDepartmentHodHistory(departmentId) {
  return apiRequest(`/api/departments/${encodeURIComponent(departmentId)}/history`);
}

export function createDepartment(payload) {
  return apiRequest("/api/departments", {
    method: "POST",
    body: payload
  });
}

export function updateDepartment(departmentId, payload) {
  return apiRequest(`/api/departments/${encodeURIComponent(departmentId)}`, {
    method: "PUT",
    body: payload
  });
}

export function assignDepartmentHod(departmentId, payload) {
  return apiRequest(`/api/departments/${encodeURIComponent(departmentId)}/assign-hod`, {
    method: "PUT",
    body: payload
  });
}

export function deleteDepartment(departmentId, { reassignToDepartmentId = null, mode = null } = {}) {
  const params = new URLSearchParams();
  if (reassignToDepartmentId != null) params.set("reassignToDepartmentId", String(reassignToDepartmentId));
  if (mode) params.set("mode", mode);
  const qs = params.toString();
  return apiRequest(`/api/departments/${encodeURIComponent(departmentId)}${qs ? "?" + qs : ""}`, {
    method: "DELETE"
  });
}
