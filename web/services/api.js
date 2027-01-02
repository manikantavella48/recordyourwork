const SESSION_KEY = "ryw_session_v1";
const PERSISTENT_USER_KEY = "ryw_persistent_user_v1";
const THEME_CACHE_KEY = "ryw_theme_cache";
const API_BASE_KEY = "ryw_api_base_url";

let memoryAccessToken = null;
let memoryUser = null;
let refreshPromise = null;
let swRegistered = false;

function isBrowser() {
  return typeof window !== "undefined";
}

export function registerServiceWorker() {
  if (!isBrowser() || swRegistered) {
    return;
  }
  if (
    "serviceWorker" in navigator &&
    (location.protocol === "https:" || location.hostname === "localhost" || location.hostname === "127.0.0.1")
  ) {
    swRegistered = true;
    navigator.serviceWorker.register("/service-worker.js").catch(() => {
      swRegistered = false;
    });
  }
}

if (isBrowser()) {
  registerServiceWorker();
}

export function getDefaultApiBaseUrl() {
  if (!isBrowser()) {
    return "http://localhost:8080";
  }
  const saved = window.sessionStorage?.getItem(API_BASE_KEY) || window.localStorage?.getItem(API_BASE_KEY);
  if (saved) {
    return saved.replace(/\/+$/, "");
  }
  const { protocol, hostname, port } = window.location;
  if (protocol === "tauri:" || hostname === "tauri.localhost" || hostname === "127.0.0.1" || hostname === "localhost") {
    if (port === "8080" || port === "3000") {
      return "";
    }
    if (!port || port === "80" || port === "443") {
      return protocol === "tauri:" ? "http://localhost:8080" : "";
    }
    return "http://localhost:8080";
  }
  return "";
}

export function setApiBaseUrl(url) {
  if (!isBrowser()) {
    return;
  }
  const clean = (url || "").trim().replace(/\/+$/, "");
  if (clean) {
    window.sessionStorage.setItem(API_BASE_KEY, clean);
  } else {
    window.sessionStorage.removeItem(API_BASE_KEY);
  }
}

function readPersistentUser() {
  if (!isBrowser() || !window.localStorage) {
    return null;
  }
  try {
    const raw = window.localStorage.getItem(PERSISTENT_USER_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    return parsed?.user || null;
  } catch {
    return null;
  }
}

export function getAccessToken() {
  if (memoryAccessToken) {
    return memoryAccessToken;
  }
  if (isBrowser() && window.sessionStorage) {
    try {
      const raw = window.sessionStorage.getItem(SESSION_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        memoryAccessToken = parsed.accessToken || null;
        memoryUser = parsed.user || memoryUser;
      }
    } catch {
      return null;
    }
  }
  return memoryAccessToken;
}

export function getCachedUser() {
  getAccessToken();
  if (memoryUser) {
    return memoryUser;
  }
  const persisted = readPersistentUser();
  if (persisted) {
    memoryUser = persisted;
  }
  return memoryUser;
}

export function setSession(authResponse, { remember = undefined } = {}) {
  if (!authResponse) {
    return;
  }
  if (authResponse.accessToken !== undefined) {
    memoryAccessToken = authResponse.accessToken || null;
  }
  if (authResponse.user) {
    memoryUser = authResponse.user;
  }
  if (isBrowser() && window.sessionStorage) {
    try {
      window.sessionStorage.setItem(
        SESSION_KEY,
        JSON.stringify({
          accessToken: memoryAccessToken,
          user: memoryUser
        })
      );
    } catch {
      // Ignore storage quota errors
    }
  }
  if (isBrowser() && window.localStorage) {
    try {
      if (remember === false) {
        window.localStorage.removeItem(PERSISTENT_USER_KEY);
      } else if (memoryUser && (remember === true || window.localStorage.getItem(PERSISTENT_USER_KEY))) {
        window.localStorage.setItem(
          PERSISTENT_USER_KEY,
          JSON.stringify({
            user: memoryUser,
            savedAt: Date.now()
          })
        );
      }
      if (memoryUser?.theme) {
        window.localStorage.setItem(THEME_CACHE_KEY, memoryUser.theme);
      }
    } catch {
      // Ignore storage quota errors
    }
  }
}

export function clearSession({ clearPersistent = true } = {}) {
  memoryAccessToken = null;
  memoryUser = null;
  if (isBrowser() && window.sessionStorage) {
    window.sessionStorage.removeItem(SESSION_KEY);
  }
  if (clearPersistent && isBrowser() && window.localStorage) {
    window.localStorage.removeItem(PERSISTENT_USER_KEY);
  }
}

async function fetchWithTimeout(url, fetchOptions = {}, timeoutMs = 20000) {
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  const externalSignal = fetchOptions.signal;
  let timer = null;
  let timedOut = false;

  if (controller) {
    if (externalSignal) {
      if (externalSignal.aborted) {
        controller.abort();
      } else {
        externalSignal.addEventListener("abort", () => controller.abort(), { once: true });
      }
    }
    if (timeoutMs > 0) {
      timer = setTimeout(() => {
        timedOut = true;
        controller.abort();
      }, timeoutMs);
    }
  }

  try {
    return await fetch(url, {
      ...fetchOptions,
      signal: controller ? controller.signal : externalSignal
    });
  } catch (err) {
    const netErr = new Error(timedOut ? "Cloud server request timed out" : (err?.message || "Network unavailable"));
    netErr.isNetworkError = true;
    netErr.isTimeout = timedOut;
    throw netErr;
  } finally {
    if (timer) clearTimeout(timer);
  }
}

export async function refreshAccessToken({ timeoutMs = 45000 } = {}) {
  if (isBrowser() && navigator.onLine === false) {
    return null;
  }
  if (refreshPromise) {
    return refreshPromise;
  }
  refreshPromise = (async () => {
    try {
      const base = getDefaultApiBaseUrl();
      const res = await fetchWithTimeout(
        `${base}/api/auth/refresh`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          credentials: "include",
          body: JSON.stringify({})
        },
        timeoutMs
      );
      if (res.status === 401 || res.status === 403) {
        clearSession({ clearPersistent: true });
        if (isBrowser()) {
          window.dispatchEvent(new CustomEvent("ryw:auth-expired"));
        }
        return null;
      }
      if (!res.ok) {
        // Preserve local offline session on 5xx (e.g., Render cold-start / temporary DB blip)
        return null;
      }
      const data = await res.json();
      setSession(data);
      return data.accessToken;
    } catch {
      return null;
    } finally {
      refreshPromise = null;
    }
  })();
  return refreshPromise;
}

export async function ensureAuthenticated({ redirectTo = "/pages/login.html" } = {}) {
  const token = getAccessToken();
  const cachedUser = getCachedUser();

  if (cachedUser) {
    if (!token && isBrowser() && navigator.onLine !== false) {
      // Refresh silently in background so UI opens instantaneously offline & during Render cold start
      void refreshAccessToken();
    }
    return cachedUser;
  }

  if (!token && isBrowser() && navigator.onLine !== false) {
    await refreshAccessToken({ timeoutMs: 8000 });
  }

  const resolvedUser = getCachedUser();
  if (!resolvedUser) {
    if (isBrowser() && redirectTo) {
      window.location.href = redirectTo;
    }
    return null;
  }
  return resolvedUser;
}

export async function apiRequest(path, options = {}) {
  const {
    method = "GET",
    body = undefined,
    headers = {},
    skipAuth = false,
    retryOn401 = true,
    timeoutMs = 20000,
    signal = undefined
  } = options;

  if (isBrowser() && navigator.onLine === false) {
    const offlineErr = new Error("You are currently offline");
    offlineErr.isNetworkError = true;
    offlineErr.status = 0;
    throw offlineErr;
  }

  if (!skipAuth && !getAccessToken()) {
    await refreshAccessToken({ timeoutMs: Math.max(timeoutMs, 30000) });
    if (!getAccessToken()) {
      const stillHasUser = Boolean(getCachedUser());
      const authWaitErr = new Error(
        stillHasUser ? "Cloud server unreachable right now" : "Session expired. Please sign in again."
      );
      authWaitErr.isNetworkError = stillHasUser;
      authWaitErr.status = stillHasUser ? 0 : 401;
      throw authWaitErr;
    }
  }

  const base = getDefaultApiBaseUrl();
  const reqHeaders = { ...headers };
  if (body !== undefined && !reqHeaders["Content-Type"]) {
    reqHeaders["Content-Type"] = "application/json";
  }
  if (!skipAuth) {
    const token = getAccessToken();
    if (token) {
      reqHeaders["Authorization"] = `Bearer ${token}`;
    }
  }

  const response = await fetchWithTimeout(
    `${base}${path}`,
    {
      method,
      headers: reqHeaders,
      credentials: "include",
      signal,
      body: body !== undefined ? (typeof body === "string" ? body : JSON.stringify(body)) : undefined
    },
    timeoutMs
  );

  if (response.status === 401 && !skipAuth && retryOn401) {
    const nextToken = await refreshAccessToken({ timeoutMs: Math.max(timeoutMs, 30000) });
    if (nextToken) {
      return apiRequest(path, { ...options, retryOn401: false });
    }
  }

  if (response.status === 204) {
    return null;
  }

  const contentType = response.headers.get("content-type") || "";
  const data = contentType.includes("application/json")
    ? await response.json().catch(() => null)
    : await response.text().catch(() => null);

  if (!response.ok) {
    const err = new Error((data && data.message) || `Request failed with status ${response.status}`);
    err.status = response.status;
    err.isNetworkError = response.status >= 502 && response.status <= 504;
    err.fieldErrors = data && data.fieldErrors ? data.fieldErrors : null;
    err.details = data && data.details ? data.details : null;
    throw err;
  }

  return data;
}
