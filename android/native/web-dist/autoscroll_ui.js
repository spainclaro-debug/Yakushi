/*
 * Auto scroll dialog for the manga reader. Enabled state is session-only and
 * turns off automatically when the reader is closed.
 */
(function () {
  "use strict";

  var AUTO_KEY = "settings:auto-scroll-speed";
  var NEXT_KEY = "settings:auto-next-seconds";
  var auto = { enabled: false, speed: loadSpeed(), nextSeconds: loadNextSeconds(), raf: 0, last: 0, acc: 0, paged: false };

  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }

  function loadSpeed() {
    var n = 5;
    try { n = parseInt(localStorage.getItem(AUTO_KEY) || "5", 10); } catch (_) {}
    return clamp(isNaN(n) ? 5 : n, 1, 10);
  }

  function loadNextSeconds() {
    var n = 5;
    try { n = parseInt(localStorage.getItem(NEXT_KEY) || "5", 10); } catch (_) {}
    return clamp(isNaN(n) ? 5 : n, 3, 120);
  }

  function setNextSeconds(n) {
    auto.nextSeconds = clamp(Math.round(n), 3, 120);
    auto.acc = 0;
    try { localStorage.setItem(NEXT_KEY, String(auto.nextSeconds)); } catch (_) {}
  }

  function autoDialog() { return document.getElementById("yakushi-autoscroll-dialog"); }

  function isPaged() {
    return !!document.getElementById("next") && !!document.getElementById("prev");
  }

  function barsVisible() {
    var top = document.querySelector(".topbar");
    return !!top && top.classList.contains("animate__slideInDown") && !top.classList.contains("animate__slideOutUp");
  }

  function settingsOpen() {
    var ms = document.querySelectorAll(".reader-settings.modal");
    for (var i = 0; i < ms.length; i++) {
      if (ms[i].classList.contains("animate__slideInUp") && !ms[i].classList.contains("animate__slideOutDown")) return true;
    }
    return false;
  }

  function autoActive() {
    return auto.enabled && !!document.querySelector("#page-list") && !settingsOpen() && !autoDialog() && !barsVisible();
  }

  function autoFrame(now) {
    if (!auto.enabled) { auto.raf = 0; return; }
    auto.raf = requestAnimationFrame(autoFrame);
    if (!autoActive()) { auto.last = 0; auto.acc = 0; return; }
    if (!auto.last) auto.last = now;
    var dt = Math.min(now - auto.last, 100);
    auto.last = now;
    var paged = isPaged();
    if (auto.paged !== paged) {
      auto.paged = paged;
      auto.acc = 0;
    }
    if (paged) {
      auto.acc += dt;
      if (auto.acc >= auto.nextSeconds * 1000) {
        auto.acc = 0;
        var next = document.getElementById("next");
        if (next) next.click();
      }
    } else {
      auto.acc += auto.speed * 60 * dt / 1000;
      if (auto.acc >= 1) {
        var px = Math.floor(auto.acc);
        window.scrollBy(0, px);
        auto.acc -= px;
      }
    }
  }

  function startAuto() {
    if (auto.enabled && !auto.raf) {
      auto.last = 0;
      auto.acc = 0;
      auto.raf = requestAnimationFrame(autoFrame);
    }
  }

  function stopAuto() {
    auto.enabled = false;
    if (auto.raf) cancelAnimationFrame(auto.raf);
    auto.raf = 0;
    auto.last = 0;
    auto.acc = 0;
  }

  function updateAutoUi() {
    var paged = isPaged();
    var title = document.getElementById("yakushi-autoscroll-title");
    var label = document.getElementById("yakushi-autoscroll-label");
    var hint = document.getElementById("yakushi-autoscroll-hint");
    var v = document.getElementById("yakushi-autoscroll-speed");
    var value = document.getElementById("yakushi-autoscroll-value");
    var nextRow = document.getElementById("yakushi-autoscroll-next-row");
    var seconds = document.getElementById("yakushi-autoscroll-seconds");
    var en = document.getElementById("yakushi-autoscroll-enable");
    var dis = document.getElementById("yakushi-autoscroll-disable");
    if (title) title.textContent = paged ? "Auto next" : "Auto scroll";
    if (label) label.textContent = paged ? "Seconds before next page" : "Scrolls per second";
    if (hint) hint.textContent = "Pauses while reader controls or settings are open.";
    if (v) {
      v.value = String(auto.speed);
      v.style.display = paged ? "none" : "";
    }
    if (value) {
      value.textContent = String(auto.speed);
      value.style.display = paged ? "none" : "";
    }
    if (nextRow) nextRow.style.display = paged ? "flex" : "none";
    if (seconds) seconds.value = String(auto.nextSeconds);
    if (en) {
      en.style.background = auto.enabled ? "var(--accent-color, var(--primary-color, #1976D2))" : "";
      en.style.color = auto.enabled ? "#fff" : "";
    }
    if (dis) {
      dis.style.background = auto.enabled ? "" : "var(--accent-color, var(--primary-color, #1976D2))";
      dis.style.color = auto.enabled ? "" : "#fff";
    }
  }

  function closeAutoDialog() {
    var sec = document.getElementById("yakushi-autoscroll-seconds");
    if (sec) {
      var n = parseInt(sec.value, 10);
      if (!isNaN(n)) setNextSeconds(n);
    }
    var old = autoDialog();
    if (old && old.parentNode) old.parentNode.removeChild(old);
  }

  function openAutoDialog() {
    closeAutoDialog();
    var overlay = document.createElement("div");
    overlay.id = "yakushi-autoscroll-dialog";
    overlay.style.cssText = "position:fixed;inset:0;z-index:6001;background:rgba(0,0,0,0.55);display:flex;align-items:center;justify-content:center;padding:1rem;box-sizing:border-box;";
    overlay.innerHTML = '<div role="dialog" aria-modal="true" aria-label="Auto scroll" style="background:var(--modal-background-color,var(--background-color,#fff));color:var(--color,#111);border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));border-radius:1rem;padding:1rem;width:min(92vw,26rem);max-height:85vh;overflow:auto;font:inherit;">'
      + '<div style="display:flex;align-items:center;justify-content:space-between;gap:0.5rem;margin-bottom:0.5rem;"><strong id="yakushi-autoscroll-title">Auto scroll</strong><button type="button" id="yakushi-autoscroll-close" aria-label="Close" style="font-size:1.4rem;line-height:1;padding:0.1rem 0.4rem;cursor:pointer;">×</button></div>'
      + '<p id="yakushi-autoscroll-hint" class="ykf-v" style="margin:0 0 0.75rem;">Pauses while reader controls or settings are open.</p>'
      + '<div class="ykf-l"><label id="yakushi-autoscroll-label" for="yakushi-autoscroll-speed">Scrolls per second</label><span id="yakushi-autoscroll-value" class="ykf-v">5</span></div>'
      + '<input id="yakushi-autoscroll-speed" class="ykf-r" type="range" min="1" max="10" step="1">'
      + '<div id="yakushi-autoscroll-next-row" style="display:none;align-items:center;gap:0.5rem;margin-top:0.25rem;"><button type="button" id="yakushi-autoscroll-minus" class="ykf-b" style="flex:0 0 auto;min-width:2.5rem;">−</button><input id="yakushi-autoscroll-seconds" type="number" min="3" max="120" step="1" inputmode="numeric" style="flex:1;min-width:0;padding:0.45rem 0.5rem;border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));border-radius:0.5rem;background:transparent;color:inherit;font:inherit;text-align:center;"><button type="button" id="yakushi-autoscroll-plus" class="ykf-b" style="flex:0 0 auto;min-width:2.5rem;">+</button></div>'
      + '<div style="display:flex;gap:0.6rem;margin-top:1rem;flex-wrap:wrap;"><button type="button" id="yakushi-autoscroll-enable" class="ykf-b">Enable</button><button type="button" id="yakushi-autoscroll-disable" class="ykf-b">Disable</button></div>'
      + '</div>';
    document.body.appendChild(overlay);
    updateAutoUi();
    var v = document.getElementById("yakushi-autoscroll-speed");
    if (v) v.addEventListener("input", function () {
      auto.speed = clamp(parseInt(v.value, 10) || 1, 1, 10);
      try { localStorage.setItem(AUTO_KEY, String(auto.speed)); } catch (_) {}
      updateAutoUi();
    });
    var sec = document.getElementById("yakushi-autoscroll-seconds");
    if (sec) {
      sec.addEventListener("input", function () {
        var n = parseInt(sec.value, 10);
        if (!isNaN(n) && n >= 3 && n <= 120) setNextSeconds(n);
      });
      sec.addEventListener("change", function () {
        var n = parseInt(sec.value, 10);
        setNextSeconds(isNaN(n) ? 3 : n);
        updateAutoUi();
      });
      sec.addEventListener("blur", function () {
        var n = parseInt(sec.value, 10);
        setNextSeconds(isNaN(n) ? 3 : n);
        updateAutoUi();
      });
    }
    var minus = document.getElementById("yakushi-autoscroll-minus");
    if (minus) minus.addEventListener("click", function () {
      setNextSeconds(auto.nextSeconds - 1);
      updateAutoUi();
    });
    var plus = document.getElementById("yakushi-autoscroll-plus");
    if (plus) plus.addEventListener("click", function () {
      setNextSeconds(auto.nextSeconds + 1);
      updateAutoUi();
    });
    var en = document.getElementById("yakushi-autoscroll-enable");
    if (en) en.addEventListener("click", function () {
      auto.enabled = true;
      startAuto();
      updateAutoUi();
    });
    var dis = document.getElementById("yakushi-autoscroll-disable");
    if (dis) dis.addEventListener("click", function () {
      stopAuto();
      updateAutoUi();
    });
    var close = document.getElementById("yakushi-autoscroll-close");
    if (close) close.addEventListener("click", closeAutoDialog);
    overlay.addEventListener("click", function (event) { if (event.target === overlay) closeAutoDialog(); });
  }

  function injectAutoButton() {
    if (!document.querySelector("#page-list")) return;
    var existing = document.getElementById("yakushi-reader-autoscroll-open");
    if (existing) {
      existing.textContent = isPaged() ? "Auto next" : "Auto scroll";
      return;
    }
    var header = document.querySelector(".reader-settings.modal .reader-settings-header");
    if (!header) return;
    var host = header.querySelector("div") || header;
    var btn = document.createElement("button");
    btn.type = "button";
    btn.id = "yakushi-reader-autoscroll-open";
    btn.textContent = isPaged() ? "Auto next" : "Auto scroll";
    btn.style.cssText = "margin-right:0.5rem;padding:0.25rem 0.6rem;border-radius:999px;border:1px solid var(--ui-glass-border,rgba(128,128,128,0.35));background:transparent;color:inherit;cursor:pointer;font:inherit;";
    btn.addEventListener("click", openAutoDialog);
    if (header.querySelector("div")) host.insertBefore(btn, host.firstChild);
    else header.appendChild(btn);
  }

  function tick() {
    if (!document.querySelector("#page-list")) {
      if (auto.enabled) stopAuto();
      closeAutoDialog();
    } else {
      injectAutoButton();
    }
  }

  setInterval(tick, 500);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
