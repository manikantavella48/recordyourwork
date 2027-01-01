import { apiRequest, getAccessToken, getDefaultApiBaseUrl, refreshAccessToken } from "./api.js";

export function fetchReport(period, date) {
  const query = date ? `?date=${encodeURIComponent(date)}` : "";
  return apiRequest(`/api/reports/${encodeURIComponent(period)}${query}`);
}

export async function downloadReportExport(period, date, format) {
  let token = getAccessToken();
  if (!token) {
    token = await refreshAccessToken();
  }
  const base = getDefaultApiBaseUrl();
  const params = new URLSearchParams({ format });
  if (date) params.set("date", date);

  const response = await fetch(
    `${base}/api/reports/${encodeURIComponent(period)}/export?${params.toString()}`,
    {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      credentials: "include"
    }
  );
  if (!response.ok) {
    throw new Error(`Export failed with HTTP ${response.status}`);
  }
  const blob = await response.blob();
  const ext = format === "excel" ? "xlsx" : format;
  const filename = `recordyourwork-${period.toLowerCase()}-${date || "report"}.${ext}`;
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}
