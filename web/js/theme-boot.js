(function () {
  try {
    var theme = null;
    var rawSession = window.sessionStorage && window.sessionStorage.getItem("ryw_session_v1");
    if (rawSession) {
      var parsed = JSON.parse(rawSession);
      theme = parsed && parsed.user && parsed.user.theme;
    }
    if (!theme && window.localStorage) {
      var rawPersist = window.localStorage.getItem("ryw_persistent_user_v1");
      if (rawPersist) {
        var persisted = JSON.parse(rawPersist);
        theme = persisted && persisted.user && persisted.user.theme;
      }
    }
    if (!theme && window.localStorage) {
      theme = window.localStorage.getItem("ryw_theme_cache");
    }
    if (theme === "DARK") {
      document.documentElement.setAttribute("data-theme", "DARK");
    } else if (theme === "SYSTEM" && window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
      document.documentElement.setAttribute("data-theme", "DARK");
    }
  } catch (e) {
    // Ignore storage access errors
  }
})();
