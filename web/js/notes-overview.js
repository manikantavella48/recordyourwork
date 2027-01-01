import { searchAllNotes } from "../services/notes-api.js";
import { initAppShell } from "./navigation.js";
import { getSkeletonHtml } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initNotesOverviewPage() {
  const user = await initAppShell("notes");
  if (!user) return;

  const searchForm = document.getElementById("notesSearchForm");
  const queryInput = document.getElementById("notesQuery");
  const listEl = document.getElementById("allNotesList");
  const alertEl = document.getElementById("notesOverviewAlert");

  async function load(q = "") {
    alertEl.classList.add("hidden");
    if (listEl) {
      listEl.innerHTML = getSkeletonHtml("cards");
    }
    try {
      const page = await searchAllNotes(q, 0, 50);
      const items = page.content || [];
      if (items.length === 0) {
        listEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No notes found. Open any activity in Daily Planner to add notes.</p>`;
        return;
      }
      listEl.innerHTML = items
        .map(
          (n) => `
        <div class="note-card">
          <div class="note-card-header">
            <div>
              <strong>${escapeHtml(n.noteTitle || "Untitled Note")}</strong>
              <span class="badge badge-info" style="margin-left:8px;">${escapeHtml(n.activityTitle)} (${escapeHtml(n.activityDate || "")})</span>
            </div>
            <a class="btn btn-secondary btn-sm" href="/pages/activity-details.html?id=${encodeURIComponent(n.activityId)}">Open Activity</a>
          </div>
          <p style="margin:6px 0;white-space:pre-wrap;">${escapeHtml(n.noteContent)}</p>
          <div style="font-size:0.75rem;color:var(--color-muted);">
            Updated: ${escapeHtml(new Date(n.updatedAt || n.createdAt).toLocaleString())}
          </div>
        </div>`
        )
        .join("");
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  if (searchForm) {
    searchForm.addEventListener("submit", (e) => {
      e.preventDefault();
      load(queryInput.value.trim());
    });
  }

  await load();
}
