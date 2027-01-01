import { apiRequest, getDefaultApiBaseUrl, setApiBaseUrl, setSession } from "../services/api.js";
import { applyTheme, initAppShell } from "./navigation.js";
import { escapeHtml, showFormFieldErrors, validateEmail, validatePasswordStrength } from "./validation.js";
import { syncEngine } from "../storage/sync-queue.js";

export function initLoginPage() {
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

      try {
        const auth = await apiRequest("/api/auth/login", {
          method: "POST",
          skipAuth: true,
          body: { email, password, rememberMe }
        });
        setSession(auth);
        window.location.href = "/pages/dashboard.html";
      } catch (err) {
        if (errorBanner) {
          errorBanner.textContent = err.message || "Invalid email or password.";
          errorBanner.classList.remove("hidden");
        }
      }
    });
  }
}

export function initRegisterPage() {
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

      try {
        const auth = await apiRequest("/api/auth/register", {
          method: "POST",
          skipAuth: true,
          body: { fullName, email, password, confirmPassword, acceptTerms }
        });
        setSession(auth);
        window.location.href = "/pages/dashboard.html";
      } catch (err) {
        if (err.fieldErrors) showFormFieldErrors(err.fieldErrors);
        if (errorBanner) {
          errorBanner.textContent = err.message;
          errorBanner.classList.remove("hidden");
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

  async function loadProfile() {
    try {
      const profile = await apiRequest("/api/users/me");
      document.getElementById("fullName").value = profile.fullName || "";
      document.getElementById("emailDisplay").value = profile.email || "";
      if (metaBox) {
        metaBox.innerHTML = `
          <span class="badge badge-info">Role: ${escapeHtml(profile.role)}</span>
          <span class="badge ${profile.emailVerified ? "badge-success" : "badge-warning"}">
            ${profile.emailVerified ? "Email Verified" : "Email Unverified"}
          </span>
          <span class="badge badge-success">Status: ${escapeHtml(profile.status)}</span>
        `;
      }
    } catch {
      document.getElementById("fullName").value = user.fullName || "";
      document.getElementById("emailDisplay").value = user.email || "";
    }
  }

  await loadProfile();

  if (form) {
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      alertBox.classList.add("hidden");
      const fullName = document.getElementById("fullName").value.trim();
      if (!fullName) {
        showFormFieldErrors({ fullName: "Full name is required." });
        return;
      }
      showFormFieldErrors({});
      try {
        const updated = await apiRequest("/api/users/me", {
          method: "PUT",
          body: { fullName }
        });
        setSession({ user: updated });
        alertBox.textContent = "Profile updated successfully.";
        alertBox.className = "alert alert-success";
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.className = "alert alert-error";
      }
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

  try {
    const profile = await apiRequest("/api/users/me");
    document.getElementById("timezone").value = profile.timezone || "Asia/Kolkata";
    document.getElementById("workingStart").value = (profile.workingStart || "09:00").slice(0, 5);
    document.getElementById("workingEnd").value = (profile.workingEnd || "18:00").slice(0, 5);
    document.getElementById("theme").value = profile.theme || "LIGHT";
    document.getElementById("language").value = profile.language || "en";
    document.getElementById("notificationEnabled").checked = Boolean(profile.notificationEnabled);
  } catch {
    document.getElementById("timezone").value = user.timezone || "Asia/Kolkata";
  }

  async function renderQueue() {
    if (!queueList) return;
    const summary = await syncEngine.getSyncSummary();
    if (summary.totalQueued === 0) {
      queueList.innerHTML = `<p style="color:var(--color-muted);margin:0;">All local records are synchronized with the cloud.</p>`;
      return;
    }
    queueList.innerHTML = summary.items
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
  }

  await renderQueue();

  if (forceSyncBtn) {
    forceSyncBtn.addEventListener("click", async () => {
      await syncEngine.flushSyncQueue({ forceRetry: true });
      await syncEngine.pullServerChanges().catch(() => null);
      await renderQueue();
    });
  }

  const backupBtn = document.getElementById("downloadBackupBtn");
  if (backupBtn) {
    backupBtn.addEventListener("click", async () => {
      try {
        const data = await apiRequest("/api/users/me/export");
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
      try {
        const updated = await apiRequest("/api/users/me", { method: "PUT", body: payload });
        setSession({ user: updated });
        applyTheme(updated.theme);
        alertBox.textContent = "Settings saved.";
        alertBox.className = "alert alert-success";
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.className = "alert alert-error";
      }
    });
  }
}
