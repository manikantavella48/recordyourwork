import {
  createGoal,
  createHabit,
  deleteGoal,
  deleteHabit,
  listGoals,
  listHabits,
  logHabit,
  updateGoalProgress
} from "../services/goals-habits-api.js";
import { formatDateInZone, shiftIsoDate } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { getSkeletonHtml } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initGoalsHabitsPage() {
  const user = await initAppShell("goals");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const today = formatDateInZone(new Date(), tz);
  document.getElementById("goalStart").value = today;
  document.getElementById("goalEnd").value = shiftIsoDate(today, 30);

  const alertEl = document.getElementById("goalsAlert");
  const goalsListEl = document.getElementById("goalsList");
  const habitsListEl = document.getElementById("habitsList");

  async function refreshAll() {
    alertEl.classList.add("hidden");
    if (goalsListEl && goalsListEl.children.length === 0) {
      goalsListEl.innerHTML = getSkeletonHtml("cards");
    }
    if (habitsListEl && habitsListEl.children.length === 0) {
      habitsListEl.innerHTML = getSkeletonHtml("cards");
    }
    try {
      const [goals, habits] = await Promise.all([listGoals(), listHabits()]);
      renderGoals(goals);
      renderHabits(habits);
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  function renderGoals(goals) {
    if (goals.length === 0) {
      goalsListEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No goals added yet.</p>`;
      return;
    }
    goalsListEl.innerHTML = goals
      .map(
        (g) => `
      <div class="note-card">
        <div class="note-card-header">
          <div>
            <strong>${escapeHtml(g.title)}</strong>
            <span class="badge ${g.status === "COMPLETED" ? "badge-success" : "badge-info"}" style="margin-left:8px;">${escapeHtml(g.status)}</span>
          </div>
          <div class="quick-actions">
            <button type="button" class="btn btn-secondary btn-sm" data-goal-progress="${g.goalId}" data-current="${g.currentValue}">Update Progress</button>
            <button type="button" class="btn btn-danger btn-sm" data-delete-goal="${g.goalId}">Delete</button>
          </div>
        </div>
        <div style="font-size:0.85rem;margin:6px 0;">
          ${g.currentValue} / ${g.targetValue} ${escapeHtml(g.unit)} (${g.progressPercentage.toFixed(0)}%) · ${g.startDate} to ${g.endDate}
        </div>
        <div style="height:10px;background:var(--color-secondary);border-radius:5px;overflow:hidden;">
          <div style="height:100%;width:${Math.min(100, g.progressPercentage)}%;background:${g.status === "COMPLETED" ? "var(--color-success)" : "var(--color-primary)"};"></div>
        </div>
      </div>`
      )
      .join("");

    goalsListEl.querySelectorAll("[data-goal-progress]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const val = prompt("Enter updated progress value:", btn.getAttribute("data-current"));
        if (val === null) return;
        await updateGoalProgress(btn.getAttribute("data-goal-progress"), Number(val));
        await refreshAll();
      });
    });

    goalsListEl.querySelectorAll("[data-delete-goal]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!confirm("Delete this goal?")) return;
        await deleteGoal(btn.getAttribute("data-delete-goal"));
        await refreshAll();
      });
    });
  }

  function renderHabits(habits) {
    if (habits.length === 0) {
      habitsListEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No habits configured yet.</p>`;
      return;
    }
    habitsListEl.innerHTML = habits
      .map(
        (h) => `
      <div class="note-card">
        <div class="note-card-header">
          <div>
            <strong>${escapeHtml(h.title)}</strong>
            <span class="badge badge-info" style="margin-left:8px;">${escapeHtml(h.recurrenceRule)}</span>
            <span class="badge ${h.doneToday ? "badge-success" : "badge-warning"}" style="margin-left:6px;">
              Streak: ${h.currentStreakDays}d · Total: ${h.totalDoneCount}
            </span>
          </div>
          <div class="quick-actions">
            <button type="button" class="btn btn-primary btn-sm" data-log-habit="${h.habitId}">
              ${h.doneToday ? "Logged Today" : "Mark Done Today"}
            </button>
            <button type="button" class="btn btn-danger btn-sm" data-delete-habit="${h.habitId}">Delete</button>
          </div>
        </div>
        ${h.description ? `<p style="margin:6px 0 0;color:var(--color-muted);font-size:0.85rem;">${escapeHtml(h.description)}</p>` : ""}
      </div>`
      )
      .join("");

    habitsListEl.querySelectorAll("[data-log-habit]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        await logHabit(btn.getAttribute("data-log-habit"), { status: "DONE" });
        await refreshAll();
      });
    });

    habitsListEl.querySelectorAll("[data-delete-habit]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!confirm("Delete this habit?")) return;
        await deleteHabit(btn.getAttribute("data-delete-habit"));
        await refreshAll();
      });
    });
  }

  document.getElementById("createGoalForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await createGoal({
        title: document.getElementById("goalTitle").value.trim(),
        targetValue: Number(document.getElementById("goalTarget").value),
        currentValue: Number(document.getElementById("goalCurrent").value || 0),
        unit: document.getElementById("goalUnit").value.trim(),
        period: document.getElementById("goalPeriod").value,
        startDate: document.getElementById("goalStart").value,
        endDate: document.getElementById("goalEnd").value
      });
      e.target.reset();
      document.getElementById("goalStart").value = today;
      document.getElementById("goalEnd").value = shiftIsoDate(today, 30);
      await refreshAll();
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  });

  document.getElementById("createHabitForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await createHabit({
        title: document.getElementById("habitTitle").value.trim(),
        description: document.getElementById("habitDesc").value.trim(),
        recurrenceRule: document.getElementById("habitRule").value
      });
      e.target.reset();
      await refreshAll();
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  });

  await refreshAll();
}
