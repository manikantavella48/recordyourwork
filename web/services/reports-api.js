import { apiRequest, getAccessToken, getDefaultApiBaseUrl, refreshAccessToken } from "./api.js";

function buildReportQuery({ period = "MONTHLY", date = "", startDate = "", endDate = "", q = "", page = null, size = null } = {}) {
  const params = new URLSearchParams();
  if (period) params.set("period", period);
  if (date) params.set("date", date);
  if (startDate) params.set("startDate", startDate);
  if (endDate) params.set("endDate", endDate);
  if (q) params.set("q", q);
  if (page != null) params.set("page", String(page));
  if (size != null) params.set("size", String(size));
  return params.toString();
}

export function fetchReport(period, date) {
  const query = date ? `?date=${encodeURIComponent(date)}` : "";
  return apiRequest(`/api/reports/${encodeURIComponent(period)}${query}`);
}

export function fetchInstitutionReport(opts = {}) {
  const qs = buildReportQuery(opts);
  return apiRequest(`/api/reports/institution${qs ? "?" + qs : ""}`);
}

export function fetchDepartmentReport(departmentId, opts = {}) {
  const qs = buildReportQuery(opts);
  return apiRequest(`/api/reports/department/${encodeURIComponent(departmentId)}${qs ? "?" + qs : ""}`);
}

export function fetchDepartmentFacultySummary(departmentId, opts = {}) {
  const qs = buildReportQuery(opts);
  return apiRequest(`/api/reports/department/${encodeURIComponent(departmentId)}/faculty${qs ? "?" + qs : ""}`);
}

export function fetchFacultyReport(facultyId, opts = {}) {
  const qs = buildReportQuery(opts);
  return apiRequest(`/api/reports/faculty/${encodeURIComponent(facultyId)}${qs ? "?" + qs : ""}`);
}

export function fetchMyWorkHours(opts = {}) {
  const qs = buildReportQuery(opts);
  return apiRequest(`/api/reports/my-work-hours${qs ? "?" + qs : ""}`);
}

export async function downloadReportExport(period, date, format) {
  return triggerAuthorizedDownload(
    `/api/reports/${encodeURIComponent(period)}/export`,
    { date, format },
    `recordyourwork-${period.toLowerCase()}-${date || "report"}`
  );
}

export async function downloadScopedReportExport(scope, targetId, { period = "MONTHLY", date = "", startDate = "", endDate = "", format = "csv" } = {}) {
  let path;
  let prefix;
  if (scope === "institution") {
    path = "/api/reports/institution/export";
    prefix = `institution-${period.toLowerCase()}`;
  } else if (scope === "department") {
    path = `/api/reports/department/${encodeURIComponent(targetId)}/export`;
    prefix = `department-${targetId}-${period.toLowerCase()}`;
  } else if (scope === "faculty") {
    path = `/api/reports/faculty/${encodeURIComponent(targetId)}/export`;
    prefix = `faculty-${targetId}-${period.toLowerCase()}`;
  } else {
    path = "/api/reports/my-work-hours/export";
    prefix = `my-work-hours-${period.toLowerCase()}`;
  }
  return triggerAuthorizedDownload(path, { period, date, startDate, endDate, format }, `${prefix}-${startDate || date || "report"}`);
}

async function triggerAuthorizedDownload(path, queryObj, filenameBase) {
  let token = getAccessToken();
  if (!token) {
    token = await refreshAccessToken();
  }
  const base = getDefaultApiBaseUrl();
  const params = new URLSearchParams();
  for (const [k, v] of Object.entries(queryObj)) {
    if (v !== "" && v != null) {
      params.set(k, String(v));
    }
  }
  const format = queryObj.format || "csv";
  const response = await fetch(`${base}${path}?${params.toString()}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    credentials: "include"
  });
  if (!response.ok) {
    throw new Error(`Export failed with HTTP ${response.status}`);
  }
  const blob = await response.blob();
  const ext = format === "excel" ? "xlsx" : format;
  const filename = `${filenameBase}.${ext}`;
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}
