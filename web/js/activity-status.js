export const ACTIVITY_STATUSES = [
  { value: "NOT_STARTED", label: "Not Started", badgeClass: "badge-info" },
  { value: "IN_PROGRESS", label: "In Progress", badgeClass: "badge-warning" },
  { value: "PARTIALLY_COMPLETED", label: "Partially Completed", badgeClass: "badge-warning" },
  { value: "COMPLETED", label: "Completed", badgeClass: "badge-success" },
  { value: "SKIPPED", label: "Skipped", badgeClass: "badge-danger" }
];

export function formatStatusBadge(status) {
  const found = ACTIVITY_STATUSES.find((s) => s.value === status) || ACTIVITY_STATUSES[0];
  return `<span class="badge ${found.badgeClass}">${found.label}</span>`;
}

export function bindStatusAndPercentageInputs(statusSelectId, pctInputId) {
  const statusEl = document.getElementById(statusSelectId);
  const pctEl = document.getElementById(pctInputId);
  if (!statusEl || !pctEl) return;

  statusEl.addEventListener("change", () => {
    const val = statusEl.value;
    if (val === "COMPLETED") {
      pctEl.value = "100";
      pctEl.readOnly = true;
    } else if (val === "NOT_STARTED") {
      pctEl.value = "0";
      pctEl.readOnly = true;
    } else {
      pctEl.readOnly = false;
      if (val === "PARTIALLY_COMPLETED" && (Number(pctEl.value) <= 0 || Number(pctEl.value) >= 100)) {
        pctEl.value = "50";
      }
    }
  });
}
