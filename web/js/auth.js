import {
  apiRequest,
  getCachedUser,
  getDefaultApiBaseUrl,
  registerServiceWorker,
  setApiBaseUrl,
  setSession
} from "../services/api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { applyTheme, getHomeRouteForRole, initAppShell, normalizeRole } from "./navigation.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml, showFormFieldErrors, validateEmail, validatePasswordStrength } from "./validation.js";

async function switchLocalUserIfNeeded(user) {
  if (!user || user.userId == null) return;
  const lastUserId = await localDb.getMeta("lastUserId").catch(() => null);
  if (lastUserId != null && String(lastUserId) !== String(user.userId)) {
    await localDb.clearUserData().catch(() => null);
  }
  await localDb.setMeta("lastUserId", user.userId).catch(() => null);
  await localDb.setMeta("currentUser", user).catch(() => null);
}

export function initLoginPage() {
  registerServiceWorker();
  const form = document.getElementById("loginForm");
  const errorBanner = document.getElementById("authErrorBanner");
  const successBanner = document.getElementById("authSuccessBanner");
  const apiUrlInput = document.getElementById("apiBaseUrl");
  const toggleBtn = document.getElementById("togglePasswordBtn");
  const passwordInput = document.getElementById("password");

  if (apiUrlInput) {
    apiUrlInput.value = getDefaultApiBaseUrl();
  }

  if (toggleBtn && passwordInput) {
    toggleBtn.addEventListener("click", () => {
      const nextType = passwordInput.type === "password" ? "text" : "password";
      passwordInput.type = nextType;
      toggleBtn.textContent = nextType === "password" ? "Show" : "Hide";
    });
  }

  const forgotBtn = document.getElementById("forgotPasswordLink");
  const forgotPanel = document.getElementById("forgotPasswordPanel");
  const resetForm = document.getElementById("resetForm");
  const urlResetToken = new URLSearchParams(window.location.search).get("resetToken");

  if (urlResetToken && forgotPanel && resetForm) {
    forgotPanel.classList.remove("hidden");
    resetForm.classList.remove("hidden");
    const resetTokenInput = document.getElementById("resetToken");
    if (resetTokenInput) resetTokenInput.value = urlResetToken;
    if (successBanner) {
      successBanner.textContent = "Password reset token detected. Enter your new password below.";
      successBanner.classList.remove("hidden");
    }
    document.getElementById("resetNewPassword")?.focus();
  }

  if (forgotBtn && forgotPanel) {
    forgotBtn.addEventListener("click", (e) => {
      e.preventDefault();
      forgotPanel.classList.toggle("hidden");
    });
  }

  const forgotForm = document.getElementById("forgotForm");
  if (forgotForm) {
    forgotForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      if (apiUrlInput) setApiBaseUrl(apiUrlInput.value);
      if (errorBanner) errorBanner.classList.add("hidden");
      if (successBanner) successBanner.classList.add("hidden");
      const email = document.getElementById("forgotEmail").value.trim();
      const submitBtn = forgotForm.querySelector('button[type="submit"]');
      const originalText = submitBtn?.textContent;
      if (submitBtn) {
        submitBtn.disabled = true;
        submitBtn.textContent = "Sending...";
      }
      try {
        const res = await apiRequest("/api/auth/forgot-password", {
          method: "POST",
          skipAuth: true,
          timeoutMs: 65000,
          body: { email }
        });
        if (res.devToken) {
          const resetTokenInput = document.getElementById("resetToken");
          if (resetTokenInput) resetTokenInput.value = res.devToken;
          if (successBanner) {
            successBanner.textContent = `${res.message} Dev Reset Token: ${res.devToken}`;
            successBanner.classList.remove("hidden");
          }
          resetForm?.classList.remove("hidden");
        } else if (res.message && (res.message.includes("not configured") || res.message.includes("failed"))) {
          if (errorBanner) {
            errorBanner.textContent = res.message;
            errorBanner.classList.remove("hidden");
          }
        } else {
          if (successBanner) {
            successBanner.textContent = res.message;
            successBanner.classList.remove("hidden");
          }
          resetForm?.classList.remove("hidden");
        }
      } catch (err) {
        if (errorBanner) {
          errorBanner.textContent = err.message;
          errorBanner.classList.remove("hidden");
        }
      } finally {
        if (submitBtn) {
          submitBtn.disabled = false;
          submitBtn.textContent = originalText;
        }
      }
    });
  }

  if (resetForm) {
    resetForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const token = document.getElementById("resetToken").value.trim();
      const newPassword = document.getElementById("resetNewPassword").value;
      const confirmPassword = document.getElementById("resetConfirmPassword").value;
      try {
        const res = await apiRequest("/api/auth/reset-password", {
          method: "POST",
          skipAuth: true,
          timeoutMs: 65000,
          body: { token, newPassword, confirmPassword }
        });
        if (successBanner) {
          successBanner.textContent = res.message;
          successBanner.classList.remove("hidden");
        }
        resetForm.classList.add("hidden");
      } catch (err) {
        if (errorBanner) {
          errorBanner.textContent = err.message;
          errorBanner.classList.remove("hidden");
        }
      }
    });
  }

  if (form) {
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      if (errorBanner) errorBanner.classList.add("hidden");
      if (successBanner) successBanner.classList.add("hidden");
      if (apiUrlInput) setApiBaseUrl(apiUrlInput.value);

      const email = document.getElementById("email").value.trim();
      const password = passwordInput.value;
      const rememberMe = document.getElementById("rememberMe")?.checked ?? true;

      const errors = {};
      if (!validateEmail(email)) errors.email = "Enter a valid email address.";
      if (!password) errors.password = "Password is required.";
      showFormFieldErrors(errors);
      if (Object.keys(errors).length > 0) return;

      const submitBtn = form.querySelector('button[type="submit"]');
      const originalBtnText = submitBtn?.textContent;
      if (submitBtn) {
        submitBtn.disabled = true;
        submitBtn.textContent = "Signing In...";
      }
      const wakeTimer = setTimeout(() => {
        if (submitBtn) submitBtn.textContent = "Waking cloud server...";
        if (successBanner) {
          successBanner.textContent = "Waking the cloud server — this only happens after inactivity and takes ~30–50s.";
          successBanner.classList.remove("hidden");
        }
      }, 2500);

      try {
        const auth = await apiRequest("/api/auth/login", {
          method: "POST",
          skipAuth: true,
          timeoutMs: 65000,
          body: { email, password, rememberMe }
        });
        setSession(auth, { remember: rememberMe });
        await switchLocalUserIfNeeded(auth.user);
        window.location.href = getHomeRouteForRole(auth.user?.role);
      } catch (err) {
        if (successBanner) successBanner.classList.add("hidden");
        if (errorBanner) {
          errorBanner.textContent = err.message || "Invalid email or password.";
          errorBanner.classList.remove("hidden");
        }
      } finally {
        clearTimeout(wakeTimer);
        if (submitBtn) {
          submitBtn.disabled = false;
          submitBtn.textContent = originalBtnText;
        }
      }
    });
  }
}

export function initRegisterPage() {
  registerServiceWorker();
  const form = document.getElementById("registerForm");
  const errorBanner = document.getElementById("authErrorBanner");
  const apiUrlInput = document.getElementById("apiBaseUrl");
  if (apiUrlInput) apiUrlInput.value = getDefaultApiBaseUrl();

  if (form) {
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      if (errorBanner) errorBanner.classList.add("hidden");
      if (apiUrlInput) setApiBaseUrl(apiUrlInput.value);

      const fullName = document.getElementById("fullName").value.trim();
      const email = document.getElementById("email").value.trim();
      const password = document.getElementById("password").value;
      const confirmPassword = document.getElementById("confirmPassword").value;
      const acceptTerms = document.getElementById("acceptTerms")?.checked ?? true;

      const errors = {};
      if (!fullName || fullName.length > 120) errors.fullName = "Full name is required (max 120 chars).";
      if (!validateEmail(email)) errors.email = "Enter a valid email address.";
      const pwdErr = validatePasswordStrength(password);
      if (pwdErr) errors.password = pwdErr;
      if (password !== confirmPassword) errors.confirmPassword = "Passwords do not match.";
      if (!acceptTerms) errors.acceptTerms = "You must accept the terms to continue.";

      showFormFieldErrors(errors);
      if (Object.keys(errors).length > 0) return;

      const submitBtn = form.querySelector('button[type="submit"]');
      const originalText = submitBtn?.textContent;
      if (submitBtn) {
        submitBtn.disabled = true;
        submitBtn.textContent = "Creating Account...";
      }
      const wakeTimer = setTimeout(() => {
        if (submitBtn) submitBtn.textContent = "Waking cloud server...";
      }, 2500);

      try {
        const auth = await apiRequest("/api/auth/register", {
          method: "POST",
          skipAuth: true,
          timeoutMs: 65000,
          body: { fullName, email, password, confirmPassword, acceptTerms }
        });
        setSession(auth, { remember: true });
        await switchLocalUserIfNeeded(auth.user);
        window.location.href = getHomeRouteForRole(auth.user?.role);
      } catch (err) {
        if (err.fieldErrors) showFormFieldErrors(err.fieldErrors);
        if (errorBanner) {
          errorBanner.textContent = err.message;
          errorBanner.classList.remove("hidden");
        }
      } finally {
        clearTimeout(wakeTimer);
        if (submitBtn) {
          submitBtn.disabled = false;
          submitBtn.textContent = originalText;
        }
      }
    });
  }
}

export async function initProfilePage() {
  const user = await initAppShell("profile");
  if (!user) return;

  const form = document.getElementById("profileForm");
  const alertBox = document.getElementById("profileAlert");
  const metaBox = document.getElementById("profileMeta");

  function renderProfile(profile) {
    document.getElementById("fullName").value = profile.fullName || "";
    document.getElementById("emailDisplay").value = profile.email || "";
    const mobileEl = document.getElementById("mobileNumber");
    if (mobileEl) mobileEl.value = profile.mobileNumber || "";
    const empEl = document.getElementById("employeeIdDisplay");
    if (empEl) empEl.value = profile.employeeId || "-";
    const deptEl = document.getElementById("departmentDisplay");
    if (deptEl) {
      deptEl.value = profile.departmentCode
        ? `${profile.departmentCode} — ${profile.departmentName || ""}`
        : "Not Assigned";
    }
    const desigEl = document.getElementById("designationDisplay");
    if (desigEl) desigEl.value = profile.designation || "-";
    const dojEl = document.getElementById("dojDisplay");
    if (dojEl) dojEl.value = profile.dateOfJoining || "-";

    if (metaBox) {
      const role = normalizeRole(profile.role);
      metaBox.innerHTML = `
        <span class="role-pill ${escapeHtml(role)}">${escapeHtml(role)}</span>
        <span class="badge ${profile.emailVerified ? "badge-success" : "badge-warning"}">
          ${profile.emailVerified ? "Email Verified" : "Email Unverified"}
        </span>
        <span class="badge badge-success">Status: ${escapeHtml(profile.status || "ACTIVE")}</span>
      `;
    }
  }

  // Instant local render
  renderProfile(user);

  // Silent background refresh
  if (navigator.onLine) {
    void (async () => {
      try {
        const profile = await apiRequest("/api/users/me");
        setSession({ user: profile });
        renderProfile(profile);
      } catch {
        // Keep cached profile
      }
    })();
  }

  if (form) {
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      alertBox.classList.add("hidden");
      const fullName = document.getElementById("fullName").value.trim();
      const mobileNumber = document.getElementById("mobileNumber")?.value.trim() ?? "";
      if (!fullName) {
        showFormFieldErrors({ fullName: "Full name is required." });
        return;
      }
      showFormFieldErrors({});
      const optimisticUser = { ...(getCachedUser() || user), fullName, mobileNumber };
      setSession({ user: optimisticUser });
      await syncEngine.enqueueAction({
        actionType: "USER_PROFILE_UPDATE",
        dedupeKey: "user-profile-name",
        payload: { fullName, mobileNumber }
      });
      alertBox.textContent = navigator.onLine
        ? "Profile updated successfully."
        : "Profile saved locally (will sync when online).";
      alertBox.className = "alert alert-success";
    });
  }
}

export async function initSettingsPage() {
  const user = await initAppShell("settings");
  if (!user) return;

  const form = document.getElementById("settingsForm");
  const alertBox = document.getElementById("settingsAlert");
  const queueList = document.getElementById("syncQueueInspector");
  const forceSyncBtn = document.getElementById("forceSyncBtn");

  function fillSettings(profile) {
    document.getElementById("timezone").value = profile.timezone || "Asia/Kolkata";
    document.getElementById("workingStart").value = (profile.workingStart || "09:00").slice(0, 5);
    document.getElementById("workingEnd").value = (profile.workingEnd || "18:00").slice(0, 5);
    document.getElementById("theme").value = profile.theme || "LIGHT";
    document.getElementById("language").value = profile.language || "en";
    document.getElementById("notificationEnabled").checked = profile.notificationEnabled !== false;
  }

  // Instant local render
  fillSettings(user);

  // Silent background refresh
  if (navigator.onLine) {
    void (async () => {
      try {
        const profile = await apiRequest("/api/users/me");
        setSession({ user: profile });
        fillSettings(profile);
      } catch {
        // Keep cached settings
      }
    })();
  }

  async function renderQueue() {
    if (!queueList) return;
    const summary = await syncEngine.getSyncSummary();
    if (summary.totalQueued === 0) {
      queueList.innerHTML = `<p style="color:var(--color-muted);margin:0;">All local records are synchronized with the cloud.</p>`;
      return;
    }
    const opCards = summary.items
      .map(
        (item) => `
      <div class="note-card">
        <div class="note-card-header">
          <strong>${escapeHtml(item.entityType)} · ${escapeHtml(item.operation)}</strong>
          <span class="badge ${item.syncState === "CONFLICT" ? "badge-danger" : "badge-warning"}">${escapeHtml(item.syncState)}</span>
        </div>
        <div style="font-size:0.8rem;color:var(--color-muted);">
          UUID: ${escapeHtml(item.recordUuid)} · Retries: ${item.retryCount || 0}
          ${item.lastError ? `<br/>Error: ${escapeHtml(item.lastError)}` : ""}
        </div>
      </div>`
      )
      .join("");
    const actionCards = (summary.pendingActions || [])
      .map(
        (a) => `
      <div class="note-card">
        <div class="note-card-header">
          <strong>${escapeHtml(a.actionType)}</strong>
          <span class="badge badge-warning">PENDING_SYNC</span>
        </div>
        <div style="font-size:0.8rem;color:var(--color-muted);">
          Retries: ${a.retryCount || 0}${a.lastError ? ` · Error: ${escapeHtml(a.lastError)}` : ""}
        </div>
      </div>`
      )
      .join("");
    queueList.innerHTML = opCards + actionCards;
  }

  const onSyncUpdated = () => {
    void renderQueue();
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  window.addEventListener("ryw:sync-status", onSyncUpdated);
  registerPageCleanup(() => {
    window.removeEventListener("ryw:data-synced", onSyncUpdated);
    window.removeEventListener("ryw:sync-status", onSyncUpdated);
  });

  await renderQueue();

  if (forceSyncBtn) {
    forceSyncBtn.addEventListener("click", async () => {
      if (!navigator.onLine) {
        alertBox.textContent = "Cannot sync while offline. Changes are safely queued in IndexedDB.";
        alertBox.className = "alert alert-warning";
        return;
      }
      forceSyncBtn.disabled = true;
      forceSyncBtn.textContent = "Syncing...";
      try {
        await syncEngine.triggerBackgroundSync({ forceRetry: true });
        await renderQueue();
      } finally {
        forceSyncBtn.disabled = false;
        forceSyncBtn.textContent = "Sync Now";
      }
    });
  }

  const backupBtn = document.getElementById("downloadBackupBtn");
  if (backupBtn) {
    backupBtn.addEventListener("click", async () => {
      try {
        let data;
        if (navigator.onLine) {
          data = await apiRequest("/api/users/me/export");
        } else {
          const [activities, notes, categories] = await Promise.all([
            localDb.getAllActivities(user.userId),
            localDb.getAllNotes(user.userId),
            localDb.getCategories()
          ]);
          data = { exportedOfflineAt: new Date().toISOString(), user: getCachedUser() || user, categories, activities, notes };
        }
        const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = "recordyourwork-backup.json";
        document.body.appendChild(a);
        a.click();
        a.remove();
        URL.revokeObjectURL(url);
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.className = "alert alert-error";
      }
    });
  }

  if (form) {
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      alertBox.classList.add("hidden");
      const payload = {
        timezone: document.getElementById("timezone").value,
        workingStart: document.getElementById("workingStart").value,
        workingEnd: document.getElementById("workingEnd").value,
        theme: document.getElementById("theme").value,
        language: document.getElementById("language").value,
        notificationEnabled: document.getElementById("notificationEnabled").checked
      };
      const optimisticUser = { ...(getCachedUser() || user), ...payload };
      setSession({ user: optimisticUser });
      applyTheme(optimisticUser.theme);
      await syncEngine.enqueueAction({
        actionType: "USER_PROFILE_UPDATE",
        dedupeKey: "user-profile-settings",
        payload
      });
      alertBox.textContent = navigator.onLine
        ? "Settings saved."
        : "Settings saved locally (will sync when online).";
      alertBox.className = "alert alert-success";
      await renderQueue();
    });
  }
}
