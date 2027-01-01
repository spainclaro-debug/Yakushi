/*
 * Settings -> Filter: a persisted colour/hue/contrast filter for manga covers
 * and reader images, with reset and black-and-white controls.
 */
(function () {
  "use strict";

  var KEY = "settings:manga-filter";
  var DEFAULTS = { color: -1, hue: 0, saturation: 100, contrast: 100, brightness: 100, bw: false };
  var OVERLAY_ID = "yakushi-filter-dialog";
  var BTN_ID = "yakushi-filter-open";
  var WRAP_ID = "yakushi-filter-svg";
  var STYLE_ID = "yakushi-filter-style";
  var state = load();

  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }

  function load() {
    var s = {};
    try { s = JSON.parse(localStorage.getItem(KEY) || "{}") || {}; } catch (_) {}
    return {
      color: typeof s.color === "number" ? clamp(Math.round(s.color), -1, 360) : -1,
      hue: typeof s.hue === "number" ? clamp(Math.round(s.hue), -180, 180) : 0,
      saturation: typeof s.saturation === "number" ? clamp(Math.round(s.saturation), 0, 100) : 100,
      contrast: typeof s.contrast === "number" ? clamp(Math.round(s.contrast), 50, 200) : 100,
      brightness: typeof s.brightness === "number" ? clamp(Math.round(s.brightness), 50, 200) : 100,
      bw: !!s.bw
    };
  }

  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(state)); } catch (_) {}
  }

  function hslToHex(h, s, l) {
    h = ((h % 360) + 360) % 360;
    s /= 100; l /= 100;
    var c = (1 - Math.abs(2 * l - 1)) * s;
    var x = c * (1 - Math.abs((h / 60) % 2 - 1));
    var m = l - c / 2;
    var r = 0, g = 0, b = 0;
    if (h < 60) { r = c; g = x; }
    else if (h < 120) { r = x; g = c; }
    else if (h < 180) { g = c; b = x; }
    else if (h < 240) { g = x; b = c; }
    else if (h < 300) { r = x; b = c; }
    else { r = c; b = x; }
    function part(v) {
      var n = Math.round((v + m) * 255).toString(16);
      return n.length < 2 ? "0" + n : n;
    }
    return "#" + part(r) + part(g) + part(b);
  }

  function ensureFilter() {
    if (document.getElementById(WRAP_ID)) return;
    if (!document.body) return;
    var wrap = document.createElement("div");
    wrap.id = WRAP_ID;
    wrap.style.cssText = "position:absolute;width:0;height:0;overflow:hidden;pointer-events:none;";
    wrap.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0"><defs><filter id="yakushi-manga-filter" color-interpolation-filters="sRGB" x="0" y="0" width="100%" height="100%"><feColorMatrix id="yakushi-f-hue" type="hueRotate" values="0" result="h"/><feComponentTransfer id="yakushi-f-con" in="h" result="c"><feFuncR type="linear" slope="1" intercept="0"/><feFuncG type="linear" slope="1" intercept="0"/><feFuncB type="linear" slope="1" intercept="0"/><feFuncA type="identity"/></feComponentTransfer><feFlood id="yakushi-f-tint" flood-color="#ffffff" result="t"/><feBlend id="yakushi-f-blend" in="c" in2="t" mode="multiply" result="b"/><feColorMatrix id="yakushi-f-bw" in="b" type="saturate" values="1"/></filter></defs></svg>';
    document.body.appendChild(wrap);
  }

  function ensureStyle() {
    if (document.getElementById(STYLE_ID)) return;
    var style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = [
      "html body.yakushi-filter-on #page-list img,",
      "html body.yakushi-filter-on .continuous-image img{filter:url(#yakushi-manga-filter)!important;}",
      ".ykf-l{display:flex;justify-content:space-between;align-items:center;margin-top:0.6rem;}",
      ".ykf-v{font-size:0.85em;opacity:0.85;}",
      ".ykf-r{width:100%;accent-color:var(--accent-color,var(--primary-color,#1976D2));}",
      ".ykf-b{flex:1;padding:0.55rem 0.75rem;border-radius:0.6rem;border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));}"
    ].join("\n");
    (document.head || document.documentElement).appendChild(style);
  }

  function apply() {
    ensureFilter();
    ensureStyle();
    if (!document.body) return;
    var hue = document.getElementById("yakushi-f-hue");
    var tint = document.getElementById("yakushi-f-tint");
    var con = document.getElementById("yakushi-f-con");
    var bw = document.getElementById("yakushi-f-bw");
    if (hue) hue.setAttribute("values", String(state.hue));
    if (tint) tint.setAttribute("flood-color", state.color < 0 || state.saturation <= 0 ? "#ffffff" : hslToHex(state.color, state.saturation, 50));
    var c = clamp(state.contrast / 100, 0.2, 2.5);
    var b = clamp(state.brightness / 100, 0.2, 2.5);
    var slope = c * b;
    var intercept = ((1 - c) / 2) * b;
    if (con) {
      var funcs = con.querySelectorAll("feFuncR, feFuncG, feFuncB");
      for (var i = 0; i < funcs.length; i++) {
        funcs[i].setAttribute("slope", String(slope));
        funcs[i].setAttribute("intercept", String(intercept));
      }
    }
    if (bw) bw.setAttribute("values", state.bw ? "0" : "1");
    var active = state.bw || (state.color >= 0 && state.saturation > 0) || state.hue !== 0 || state.contrast !== 100 || state.brightness !== 100;
    if (document.body.classList.contains("yakushi-filter-on") !== active) {
      document.body.classList.toggle("yakushi-filter-on", active);
    }
  }

  function injectButton() {
    if (location.pathname.indexOf("/settings") !== 0) return;
    if (document.getElementById(BTN_ID)) return;
    var lists = document.querySelectorAll(".settings-page .content ul.list.group");
    var perf = null;
    for (var i = 0; i < lists.length; i++) {
      var items = lists[i].querySelectorAll(".list-item");
      for (var j = 0; j < items.length; j++) {
        if ((items[j].textContent || "").trim() === "Performance Mode") perf = items[j];
      }
    }
    var item = document.createElement("a");
    item.id = BTN_ID;
    item.className = "list-item";
    item.setAttribute("role", "button");
    item.setAttribute("tabindex", "0");
    item.textContent = "Filter";
    item.style.cursor = "pointer";
    if (perf && perf.parentNode) perf.parentNode.insertBefore(item, perf.nextSibling);
    else if (lists.length) lists[0].appendChild(item);
  }

  function updateDialog() {
    var color = document.getElementById("yakushi-filter-color");
    var hue = document.getElementById("yakushi-filter-hue");
    var saturation = document.getElementById("yakushi-filter-saturation");
    var contrast = document.getElementById("yakushi-filter-contrast");
    var brightness = document.getElementById("yakushi-filter-brightness");
    var colorLabel = document.getElementById("yakushi-filter-color-label");
    var hueLabel = document.getElementById("yakushi-filter-hue-label");
    var saturationLabel = document.getElementById("yakushi-filter-saturation-label");
    var contrastLabel = document.getElementById("yakushi-filter-contrast-label");
    var brightnessLabel = document.getElementById("yakushi-filter-brightness-label");
    var bwButton = document.getElementById("yakushi-filter-bw");
    if (color) color.value = String(state.color);
    if (hue) hue.value = String(state.hue);
    if (saturation) saturation.value = String(state.saturation);
    if (contrast) contrast.value = String(state.contrast);
    if (brightness) brightness.value = String(state.brightness);
    if (colorLabel) {
      colorLabel.textContent = state.color < 0 ? (state.bw ? "Black & White" : "Off") : (state.saturation <= 0 ? "#ffffff" : hslToHex(state.color, state.saturation, 50));
    }
    if (hueLabel) hueLabel.textContent = state.hue + "°";
    if (saturationLabel) saturationLabel.textContent = state.saturation + "%";
    if (contrastLabel) contrastLabel.textContent = state.contrast + "%";
    if (brightnessLabel) brightnessLabel.textContent = state.brightness + "%";
    if (bwButton) {
      bwButton.style.background = state.bw ? "var(--accent-color, var(--primary-color, #1976D2))" : "";
      bwButton.style.color = state.bw ? "#fff" : "";
      bwButton.style.borderColor = state.bw ? "var(--accent-color, var(--primary-color, #1976D2))" : "";
    }
  }

  function closeDialog() {
    var old = document.getElementById(OVERLAY_ID);
    if (old && old.parentNode) old.parentNode.removeChild(old);
  }

  function openDialog() {
    closeDialog();
    var overlay = document.createElement("div");
    overlay.id = OVERLAY_ID;
    overlay.style.cssText = "position:fixed;inset:0;z-index:6000;background:rgba(0,0,0,0.55);display:flex;align-items:center;justify-content:center;padding:1rem;box-sizing:border-box;";
    overlay.innerHTML = '<div role="dialog" aria-modal="true" aria-label="Filter" style="background:var(--modal-background-color,var(--background-color,#fff));color:var(--color,#111);border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));border-radius:1rem;padding:1rem;width:min(92vw,26rem);max-height:85vh;overflow:auto;font:inherit;">'
      + '<div style="display:flex;align-items:center;justify-content:space-between;gap:0.5rem;margin-bottom:0.5rem;"><strong>Filter</strong><button type="button" id="yakushi-filter-close" aria-label="Close" style="font-size:1.4rem;line-height:1;padding:0.1rem 0.4rem;cursor:pointer;">×</button></div>'
      + '<p style="margin:0 0 0.75rem;font-size:0.85em;opacity:0.8;">Colour filter for manga covers and reader pages.</p>'
      + '<div style="display:flex;justify-content:space-between;align-items:center;"><label for="yakushi-filter-color">Color</label><span id="yakushi-filter-color-label" class="ykf-v">Off</span></div>'
      + '<input id="yakushi-filter-color" type="range" min="-1" max="360" step="1" style="width:100%;height:1.2rem;border-radius:999px;background:linear-gradient(90deg,hsl(0,100%,50%),hsl(60,100%,50%),hsl(120,100%,50%),hsl(180,100%,50%),hsl(240,100%,50%),hsl(300,100%,50%),hsl(360,100%,50%));accent-color:var(--accent-color,var(--primary-color,#1976D2));">'
      + '<div class="ykf-l"><label for="yakushi-filter-hue">Hue</label><span id="yakushi-filter-hue-label" class="ykf-v">0°</span></div>'
      + '<input id="yakushi-filter-hue" type="range" min="-180" max="180" step="1" class="ykf-r">'
      + '<div class="ykf-l"><label for="yakushi-filter-saturation">Saturation</label><span id="yakushi-filter-saturation-label" class="ykf-v">100%</span></div>'
      + '<input id="yakushi-filter-saturation" type="range" min="0" max="100" step="1" class="ykf-r">'
      + '<div class="ykf-l"><label for="yakushi-filter-contrast">Contrast</label><span id="yakushi-filter-contrast-label" class="ykf-v">100%</span></div>'
      + '<input id="yakushi-filter-contrast" type="range" min="50" max="200" step="1" class="ykf-r">'
      + '<div class="ykf-l"><label for="yakushi-filter-brightness">Brightness</label><span id="yakushi-filter-brightness-label" class="ykf-v">100%</span></div>'
      + '<input id="yakushi-filter-brightness" type="range" min="50" max="200" step="1" class="ykf-r">'
      + '<div style="display:flex;gap:0.6rem;margin-top:1rem;flex-wrap:wrap;"><button type="button" id="yakushi-filter-reset" class="ykf-b">Reset</button><button type="button" id="yakushi-filter-bw" class="ykf-b">Black & White</button></div>'
      + '</div>';
    document.body.appendChild(overlay);
    updateDialog();
    var color = document.getElementById("yakushi-filter-color");
    var hue = document.getElementById("yakushi-filter-hue");
    var saturation = document.getElementById("yakushi-filter-saturation");
    var contrast = document.getElementById("yakushi-filter-contrast");
    var brightness = document.getElementById("yakushi-filter-brightness");
    var bwButton = document.getElementById("yakushi-filter-bw");
    if (color) color.addEventListener("input", function () {
      state.color = parseInt(color.value, 10);
      if (state.color >= 0) state.bw = false;
      save(); apply(); updateDialog();
    });
    if (hue) hue.addEventListener("input", function () {
      state.hue = parseInt(hue.value, 10);
      save(); apply(); updateDialog();
    });
    if (saturation) saturation.addEventListener("input", function () {
      state.saturation = parseInt(saturation.value, 10);
      save(); apply(); updateDialog();
    });
    if (contrast) contrast.addEventListener("input", function () {
      state.contrast = parseInt(contrast.value, 10);
      save(); apply(); updateDialog();
    });
    if (brightness) brightness.addEventListener("input", function () {
      state.brightness = parseInt(brightness.value, 10);
      save(); apply(); updateDialog();
    });
    if (bwButton) bwButton.addEventListener("click", function () {
      state.bw = !state.bw;
      save(); apply(); updateDialog();
    });
    var reset = document.getElementById("yakushi-filter-reset");
    if (reset) reset.addEventListener("click", function () {
      state = { color: -1, hue: 0, saturation: 100, contrast: 100, brightness: 100, bw: false };
      save(); apply(); updateDialog();
    });
    var close = document.getElementById("yakushi-filter-close");
    if (close) close.addEventListener("click", closeDialog);
    overlay.addEventListener("click", function (event) {
      if (event.target === overlay) closeDialog();
    });
    document.addEventListener("keydown", onKeyDown);
  }

  function onKeyDown(event) {
    if (event.key === "Escape" || event.key === "Esc") {
      closeDialog();
      document.removeEventListener("keydown", onKeyDown);
    }
  }

  document.addEventListener("click", function (event) {
    var target = event.target;
    if (!target || !target.closest) return;
    if (target.closest("#" + BTN_ID) || target.closest("#yakushi-reader-filter-open")) {
      event.preventDefault();
      openDialog();
    }
  });
  document.addEventListener("keydown", function (event) {
    var target = event.target;
    if (target && (target.id === BTN_ID || target.id === "yakushi-reader-filter-open") && (event.key === "Enter" || event.key === " ")) {
      event.preventDefault();
      openDialog();
    }
  });

  function injectReaderButton() {
    if (!document.querySelector("#page-list")) return;
    if (document.getElementById("yakushi-reader-filter-open")) return;
    var modals = document.querySelectorAll(".reader-settings.modal");
    for (var i = 0; i < modals.length; i++) {
      var modal = modals[i];
      var txt = modal.textContent || "";
      if (txt.indexOf("Reader Mode") === -1 && txt.indexOf("Webtoon layout detected") === -1 && txt.indexOf("Fit Width") === -1) continue;
      var header = modal.querySelector(".reader-settings-header");
      var host = header ? (header.querySelector("div") || header) : modal;
      var btn = document.createElement("button");
      btn.type = "button";
      btn.id = "yakushi-reader-filter-open";
      btn.textContent = "Filter";
      btn.style.cssText = "margin-right:0.5rem;padding:0.25rem 0.6rem;border-radius:999px;border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));background:transparent;color:inherit;cursor:pointer;font:inherit;";
      if (header && header.querySelector("div")) host.insertBefore(btn, host.firstChild);
      else modal.insertBefore(btn, modal.firstChild);
      return;
    }
  }

  function tick() {
    injectButton();
    injectReaderButton();
    apply();
  }
  try {
    var observer = new MutationObserver(tick);
    observer.observe(document.documentElement, { childList: true, subtree: true });
  } catch (_) {}
  setInterval(tick, 500);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
