import {
  deleteActivity,
  getActivity,
  listCategories,
  updateActivityStatus
} from "../services/activity-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { bindStatusAndPercentageInputs, formatStatusBadge } from "./activity-status.js";
import { formatDateInZone } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { initNotesSection } from "./notes.js";
import { navigateTo } from "./router.js";
import { escapeHtml, showFormFieldErrors, validateActivityForm } from "./validation.js";

async function populateCategoryDropdown(selectId, selectedId = null) {
  const select = document.getElementById(selectId);
  if (!select) return;

  let categories = [];
  try {
    categories = await listCategories();
    await localDb.saveCategories(categories);
  } catch {
    categories = await localDb.getCategories();
  }

  select.innerHTML =
    `<option value="">-- No Category --</option>` +
    categories
      .map(
        (c) =>
          `<option value="${c.categoryId}" ${String(selectedId) === String(c.categoryId) ? "selected" : ""}>${escapeHtml(c.categoryName)}</option>`
      )
      .join("");
}

export async function initAddActivityPage() {
  const user = await initAppShell("add-activity");
  if (!user) return;

  const params = new URLSearchParams(window.location.search);
  const tz = user.timezone || "Asia/Kolkata";
  const defaultDate = params.get("date") || formatDateInZone(new Date(), tz);
  const defaultStart = params.get("start") || "09:00";
  const defaultTitle = params.get("title") || "";
  const defaultEnd = params.get("end");
  const defaultPriority = params.get("priority");

  if (defaultTitle) {
    document.getElementById("title").value = defaultTitle;
  }
  if (defaultPriority) {
    document.getElementById("priority").value = defaultPriority;
  }

  document.getElementById("activityDate").value = defaultDate;
  document.getElementById("startTime").value = defaultStart;
  const startHour = Number(defaultStart.slice(0, 2));
  const fallbackEnd = startHour >= 23 ? "23:59" : `${String(startHour + 1).padStart(2, "0")}:00`;
  document.getElementById("endTime").value = defaultEnd || fallbackEnd;

  await populateCategoryDropdown("categoryId");
  bindStatusAndPercentageInputs("status", "completionPercentage");

  const form = document.getElementById("activityForm");
  const alertBox = document.getElementById("activityAlert");

  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    alertBox.classList.add("hidden");

    const payload = readActivityFormValues();
    const errors = validateActivityForm(payload);
    showFormFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    try {
      await syncEngine.saveActivityOfflineFirst(payload, { isEdit: false, userId: user.userId });
      await navigateTo(`/pages/daily-planner.html?date=${encodeURIComponent(payload.activityDate)}`);
    } catch (err) {
      alertBox.textContent = err.message;
      alertBox.className = "alert alert-error";
    }
  });
}

export async function initEditActivityPage() {
  const user = await initAppShell("daily-planner");
  if (!user) return;

  const params = new URLSearchParams(window.location.search);
  const id = params.get("id");
  const uuid = params.get("uuid");
  const alertBox = document.getElementById("activityAlert");

  let activity = null;
  try {
    if (id) {
      activity = await getActivity(id);
      await localDb.saveActivity({ ...activity, syncState: "SYNCED" });
    } else if (uuid) {
      activity = await localDb.getActivityByIdOrUuid(uuid);
    }
  } catch {
    activity = await localDb.getActivityByIdOrUuid(id || uuid);
  }

  if (!activity) {
    alertBox.textContent = "Activity not found.";
    alertBox.className = "alert alert-error";
    return;
  }

  document.getElementById("title").value = activity.title || "";
  document.getElementById("description").value = activity.description || "";
  document.getElementById("activityDate").value = activity.activityDate || "";
  document.getElementById("startTime").value = (activity.startTime || "").slice(0, 5);
  document.getElementById("endTime").value = (activity.endTime || "").slice(0, 5);
  document.getElementById("priority").value = activity.priority || "MEDIUM";
  document.getElementById("status").value = activity.status || "NOT_STARTED";
  document.getElementById("completionPercentage").value = activity.completionPercentage ?? 0;
  document.getElementById("remarks").value = activity.remarks || "";

  await populateCategoryDropdown("categoryId", activity.categoryId);
  bindStatusAndPercentageInputs("status", "completionPercentage");

  const form = document.getElementById("activityForm");
  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    alertBox.classList.add("hidden");

    const payload = {
      ...readActivityFormValues(),
      activityUuid: activity.activityUuid,
      activityId: activity.activityId,
      version: activity.version ?? 0
    };
    const errors = validateActivityForm(payload);
    showFormFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    try {
      const saved = await syncEngine.saveActivityOfflineFirst(payload, { isEdit: true, userId: user.userId });
      if (saved?.syncState === "CONFLICT") {
        alertBox.textContent = "Version conflict detected! Open the Daily Planner to choose between your edit and the server version.";
        alertBox.className = "alert alert-error";
        return;
      }
      await navigateTo(`/pages/daily-planner.html?date=${encodeURIComponent(payload.activityDate)}`);
    } catch (err) {
      alertBox.textContent = err.message;
      alertBox.className = "alert alert-error";
    }
  });
}

export async function initActivityDetailsPage() {
  const user = await initAppShell("daily-planner");
  if (!user) return;

  const params = new URLSearchParams(window.location.search);
  const id = params.get("id");
  const uuid = params.get("uuid");
  const alertBox = document.getElementById("detailsAlert");

  let activity = null;
  async function loadActivity() {
    try {
      if (id) {
        activity = await getActivity(id);
        await localDb.saveActivity({ ...activity, syncState: "SYNCED" });
      } else {
        activity = await localDb.getActivityByIdOrUuid(uuid);
      }
    } catch {
      activity = await localDb.getActivityByIdOrUuid(id || uuid);
    }
    if (!activity) {
      alertBox.textContent = "Activity not found or inaccessible.";
      alertBox.className = "alert alert-error";
      return;
    }
    renderDetails(activity);
  }

  await loadActivity();
  if (!activity) return;

  await initNotesSection({
    activityId: activity.activityId,
    activityUuid: activity.activityUuid,
    userId: user.userId
  });

  const statusForm = document.getElementById("quickStatusForm");
  bindStatusAndPercentageInputs("statusSelect", "statusCompletion");
  if (statusForm) {
    statusForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      alertBox.classList.add("hidden");
      const status = document.getElementById("statusSelect").value;
      const pct = Number(document.getElementById("statusCompletion").value);
      const remarks = document.getElementById("statusRemarks").value.trim();

      try {
        if (activity.activityId != null && navigator.onLine) {
          activity = await updateActivityStatus(activity.activityId, {
            status,
            completionPercentage: pct,
            remarks: remarks || null,
            version: activity.version
          });
          await localDb.saveActivity({ ...activity, syncState: "SYNCED" });
        } else {
          activity = await syncEngine.saveActivityOfflineFirst(
            { ...activity, status, completionPercentage: status === "COMPLETED" ? 100 : pct, remarks },
            { isEdit: true, userId: user.userId }
          );
        }
        renderDetails(activity);
        alertBox.textContent = "Status updated.";
        alertBox.className = "alert alert-success";
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.className = "alert alert-error";
      }
    });
  }

  const deleteBtn = document.getElementById("deleteActivityBtn");
  if (deleteBtn) {
    deleteBtn.addEventListener("click", async () => {
      if (!confirm("Delete this activity?")) return;
      try {
        if (activity.activityId != null && navigator.onLine) {
          await deleteActivity(activity.activityId);
        }
        await syncEngine.deleteActivityOfflineFirst(activity.activityUuid);
        await navigateTo(`/pages/daily-planner.html?date=${encodeURIComponent(activity.activityDate)}`);
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.className = "alert alert-error";
      }
    });
  }
}

function renderDetails(a) {
  document.getElementById("activityTitle").textContent = a.title;
  document.getElementById("activityDescription").textContent = a.description || "No description provided.";
  document.getElementById("activityStatusBadge").innerHTML = formatStatusBadge(a.status);
  document.getElementById("metaDate").textContent = a.activityDate;
  document.getElementById("metaTime").textContent = `${(a.startTime || "").slice(0, 5)} – ${(a.endTime || "").slice(0, 5)}`;
  document.getElementById("metaDuration").textContent = `${a.plannedDurationMinutes ?? 0} min planned / ${a.actualDurationMinutes ?? 0} min actual`;
  document.getElementById("metaCategory").textContent = a.categoryName || "Uncategorized";
  document.getElementById("metaPriority").textContent = a.priority || "MEDIUM";
  document.getElementById("metaCompletion").textContent = `${a.completionPercentage ?? 0}% (v${a.version ?? 0})`;

  const idQuery = a.activityId != null ? `id=${encodeURIComponent(a.activityId)}` : `uuid=${encodeURIComponent(a.activityUuid)}`;
  document.getElementById("editActivityLink").href = `/pages/edit-activity.html?${idQuery}`;
  document.getElementById("backToPlannerLink").href = `/pages/daily-planner.html?date=${encodeURIComponent(a.activityDate)}`;

  document.getElementById("statusSelect").value = a.status;
  document.getElementById("statusCompletion").value = a.completionPercentage ?? 0;
  document.getElementById("statusRemarks").value = a.remarks || "";
}

function readActivityFormValues() {
  const catVal = document.getElementById("categoryId").value;
  return {
    title: document.getElementById("title").value.trim(),
    description: document.getElementById("description").value.trim(),
    activityDate: document.getElementById("activityDate").value,
    startTime: document.getElementById("startTime").value,
    endTime: document.getElementById("endTime").value,
    categoryId: catVal ? Number(catVal) : null,
    priority: document.getElementById("priority").value,
    status: document.getElementById("status").value,
    completionPercentage: Number(document.getElementById("completionPercentage").value || 0),
    remarks: document.getElementById("remarks").value.trim()
  };
}
