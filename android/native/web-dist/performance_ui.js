/*
 * Performance Mode: keep Appearance reachable and allow the accent color
 * picker to work, while Theme mode and frosted-glass blur stay locked.
 * The chosen accent is re-applied on every page because Performance Mode
 * normally resets the themed palette on load.
 */
(function () {
  "use strict";

  var STYLE_ID = "yakushi-performance-appearance";
  var PALETTE_KEY = "settings:theme-palette";
  var VARS = ["--accent-color", "--primary-color", "--bottombar-active-color"];
  var applied = null;

  function injectStyle() {
    if (document.getElementById(STYLE_ID)) return;
    var style = document.createElement("style");
    style.id = STYLE_ID;
    var css = [
      'body.performance-mode .settings-page a[href="/settings/appearance"]{opacity:1!important;pointer-events:auto!important;filter:none!important;}',
      'body.performance-mode .appearance-settings{opacity:1!important;pointer-events:auto!important;filter:none!important;}',
      'body.performance-mode .appearance-settings *{pointer-events:auto!important;}',
      'body.performance-mode .appearance-settings > div:first-child label,',
      'body.performance-mode .appearance-settings > div:first-child button{pointer-events:none!important;opacity:.45!important;filter:grayscale(1)!important;}',
      'body.performance-mode.yakushi-accent .bottombar a.active,',
      'body.performance-mode.yakushi-accent .bottombar button.active,',
      'body.performance-mode.yakushi-accent .edit-action a.active,',
      'body.performance-mode.yakushi-accent .edit-action button.active{color:var(--accent-color)!important;background-color:color-mix(in srgb,var(--accent-color) 16%,transparent)!important;border-color:var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent .bottombar a.active span,',
      'body.performance-mode.yakushi-accent .bottombar button.active span{color:var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent .library-tab.active{color:var(--accent-color)!important;border-color:var(--accent-color)!important;box-shadow:inset 0 2px 0 var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent .action-button.active{background-color:color-mix(in srgb,var(--accent-color) 82%,transparent)!important;color:#fff!important;}',
      'body.performance-mode.yakushi-accent .manga-cover{border-color:color-mix(in srgb,var(--accent-color) 42%,var(--ui-glass-border))!important;}',
      'body.performance-mode.yakushi-accent .spinner .loader{border-top-color:var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent input[type=checkbox]:checked,body.performance-mode.yakushi-accent input[type=radio]:checked{background-color:var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent input.tri-state[type=radio]:checked+svg,body.performance-mode.yakushi-accent .source-action{color:var(--accent-color)!important;}',
      'body.performance-mode.yakushi-accent .manga-cover .unread-badge{background-color:var(--accent-color)!important;}'
    ].join("\n");
    style.textContent = css;
    (document.head || document.documentElement).appendChild(style);
  }

  function parseHex(value) {
    if (!value) return null;
    var h = String(value).trim().replace("#", "");
    if (h.length === 3) h = h.split("").map(function (c) { return c + c; }).join("");
    if (!/^[0-9a-fA-F]{6}$/.test(h)) return null;
    var n = parseInt(h, 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  }

  function hex(rgb) {
    return "#" + rgb.map(function (c) {
      var s = Math.max(0, Math.min(255, Math.round(c))).toString(16);
      return s.length < 2 ? "0" + s : s;
    }).join("");
  }

  function removeVar(name) {
    document.documentElement.style.removeProperty(name);
    if (document.body) document.body.style.removeProperty(name);
  }

  function clearApplied() {
    if (!applied) return;
    for (var i = 0; i < VARS.length; i++) {
      if (
        document.documentElement.style.getPropertyValue(VARS[i]) === applied[VARS[i]] ||
        (document.body && document.body.style.getPropertyValue(VARS[i]) === applied[VARS[i]])
      ) removeVar(VARS[i]);
    }
    applied = null;
    if (document.body && document.body.classList.contains("yakushi-accent")) document.body.classList.remove("yakushi-accent");
  }

  function applyAccent() {
    var body = document.body;
    if (!body) return;
    if (!body.classList.contains("performance-mode")) {
      clearApplied();
      if (body.classList.contains("yakushi-accent")) body.classList.remove("yakushi-accent");
      return;
    }
    var raw = "";
    try { raw = localStorage.getItem(PALETTE_KEY) || ""; } catch (_) {}
    var palette = null;
    try { palette = raw ? JSON.parse(raw) : null; } catch (_) {}
    var accent = palette && parseHex(palette.accent);
    if (!accent) {
      clearApplied();
      if (body.classList.contains("yakushi-accent")) body.classList.remove("yakushi-accent");
      return;
    }
    var primary = parseHex(palette.primary) ? palette.primary : palette.accent;
    var values = {};
    values["--accent-color"] = palette.accent;
    values["--primary-color"] = primary;
    values["--bottombar-active-color"] = palette.accent;
    for (var i = 0; i < VARS.length; i++) {
      document.documentElement.style.setProperty(VARS[i], values[VARS[i]]);
      body.style.setProperty(VARS[i], values[VARS[i]]);
    }
    applied = values;
    if (!body.classList.contains("yakushi-accent")) body.classList.add("yakushi-accent");
  }

  function lockControls() {
    var on = document.body && document.body.classList.contains("performance-mode");
    var first = document.querySelector(".appearance-settings > div:first-child");
    if (!first) return;
    var buttons = first.querySelectorAll("button");
    for (var i = 0; i < buttons.length; i++) {
      var button = buttons[i];
      if (on) {
        if (!button.disabled) {
          button.disabled = true;
          button.setAttribute("aria-disabled", "true");
          button.title = "Locked in Performance Mode";
        }
      } else if (button.getAttribute("aria-disabled") === "true") {
        button.disabled = false;
        button.removeAttribute("aria-disabled");
        if (button.title === "Locked in Performance Mode") button.removeAttribute("title");
      }
    }
  }

  function update() {
    injectStyle();
    lockControls();
    applyAccent();
  }

  try {
    var observer = new MutationObserver(update);
    observer.observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ["class"] });
  } catch (_) {}
  setInterval(update, 400);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", update);
  else update();
})();
