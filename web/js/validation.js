export function escapeHtml(str) {
  return String(str ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

export function validateEmail(email) {
  const value = (email || "").trim();
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
}

export function validatePasswordStrength(password) {
  if (!password || password.length < 8 || password.length > 72) {
    return "Password must be between 8 and 72 characters.";
  }
  if (!/[A-Z]/.test(password) || !/[a-z]/.test(password) || !/[0-9]/.test(password)) {
    return "Password must include at least one uppercase letter, one lowercase letter, and one number.";
  }
  return null;
}

export function validateActivityForm({ title, activityDate, startTime, endTime, status, completionPercentage }) {
  const errors = {};
  if (!title || !title.trim()) {
    errors.title = "Title is required.";
  } else if (title.trim().length > 200) {
    errors.title = "Title must not exceed 200 characters.";
  }
  if (!activityDate) {
    errors.activityDate = "Date is required.";
  }
  if (!startTime) {
    errors.startTime = "Start time is required.";
  }
  if (!endTime) {
    errors.endTime = "End time is required.";
  }
  if (startTime && endTime && endTime <= startTime) {
    errors.endTime = "End time must be after start time (split overnight activities at midnight).";
  }

  const pct = completionPercentage === "" || completionPercentage == null ? null : Number(completionPercentage);
  if (pct != null && (Number.isNaN(pct) || pct < 0 || pct > 100)) {
    errors.completionPercentage = "Completion percentage must be between 0 and 100.";
  }
  if (status === "PARTIALLY_COMPLETED" && (pct == null || pct <= 0 || pct >= 100)) {
    errors.completionPercentage = "Partially completed requires a percentage between 1 and 99.";
  }
  if (status === "NOT_STARTED" && pct != null && pct !== 0) {
    errors.completionPercentage = "Not started activity must have 0% completion.";
  }
  if (status === "IN_PROGRESS" && pct === 100) {
    errors.completionPercentage = "Use Completed status when completion is 100%.";
  }

  return errors;
}

export function showFormFieldErrors(fieldErrors) {
  document.querySelectorAll(".field-error").forEach((el) => {
    el.textContent = "";
  });
  document.querySelectorAll(".form-control.invalid").forEach((el) => {
    el.classList.remove("invalid");
  });
  if (!fieldErrors) return;
  for (const [field, msg] of Object.entries(fieldErrors)) {
    const errEl = document.querySelector(`[data-error-for="${field}"]`);
    const inputEl = document.getElementById(field) || document.querySelector(`[name="${field}"]`);
    if (errEl) errEl.textContent = msg;
    if (inputEl) inputEl.classList.add("invalid");
  }
}
