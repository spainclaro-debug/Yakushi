/*
 * Reader enhancements:
 *  - remove the "All" fit option
 *  - smooth two-finger pinch zoom on the manga page
 *  - "Start reading" on unread library and catalogue/browse manga
 */
(function () {
  "use strict";

  var START_ID = "yakushi-start-reading";
  var routeKey = null;
  var mangaData = null;
  var loadingKey = null;
  var lastList = null;
  var prevDefault = true;
  var view = { s: 1, x: 0, y: 0 };

  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }

  function token() {
    var raw = "";
    try { raw = localStorage.getItem("token") || ""; } catch (_) { return ""; }
    try { var p = JSON.parse(raw); if (typeof p === "string") return p; } catch (_) {}
    return raw.replace(/^"|"$/g, "");
  }

  function haptic() {
    try { if (window.YashiAndroid && window.YashiAndroid.haptic) { window.YashiAndroid.haptic(); return; } } catch (_) {}
    try { if (window.TanoshiApp && window.TanoshiApp.haptic) { window.TanoshiApp.haptic(); return; } } catch (_) {}
    try { if (navigator.vibrate) navigator.vibrate(15); } catch (_) {}
  }

  function defaultHaptic(s) {
    var d = Math.abs(s - 1) < 0.02;
    if (d && !prevDefault) haptic();
    prevDefault = d;
  }

  function zoomBadge(show, s) {
    var e = document.getElementById("yakushi-pinch-zoom");
    if (!e) {
      e = document.createElement("div");
      e.id = "yakushi-pinch-zoom";
      e.style.cssText = "position:fixed;top:calc(env(safe-area-inset-top) + 8px);left:8px;z-index:9999;padding:0.25rem 0.5rem;border-radius:0.4rem;background:rgba(0,0,0,0.65);color:#fff;font-size:0.8rem;line-height:1.2;pointer-events:none;";
      document.body.appendChild(e);
    }
    e.textContent = Math.round((s || 1) * 100) + "%";
    e.style.display = show ? "block" : "none";
  }

  function zoomLabel() {
    var zi = document.getElementById("zoom-in");
    if (!zi || !zi.parentElement) return null;
    var ss = zi.parentElement.querySelectorAll("span");
    for (var i = 0; i < ss.length; i++) {
      if (/^\d+%$/.test((ss[i].textContent || "").trim())) return ss[i];
    }
    return null;
  }

  function applyView() {
    var list = document.getElementById("page-list");
    if (!list) { lastList = null; return; }
    if (list !== lastList) {
      lastList = list;
      view = { s: 1, x: 0, y: 0 };
      prevDefault = true;
      list.style.transformOrigin = "0 0";
    }
    if (view.s === 1 && view.x === 0 && view.y === 0) {
      list.style.transform = "";
      list.style.willChange = "";
    } else {
      list.style.transform = "translate(" + view.x + "px," + view.y + "px) scale(" + view.s + ")";
      list.style.willChange = "transform";
    }
    var lab = zoomLabel();
    if (lab) lab.textContent = Math.round(view.s * 100) + "%";
  }

  function zoomBy(delta) {
    var list = document.getElementById("page-list");
    if (!list) return;
    var ns = clamp(view.s + delta, 0.25, 4);
    var cx = window.innerWidth / 2;
    var cy = window.innerHeight / 2;
    var rect = list.getBoundingClientRect();
    var left = rect.left - view.x;
    var top = rect.top - view.y;
    var lx = (cx - left - view.x) / view.s;
    var ly = (cy - top - view.y) / view.s;
    view = { s: ns, x: cx - left - ns * lx, y: cy - top - ns * ly };
    applyView();
    defaultHaptic(ns);
  }

  // Use the same transform-based zoom for the + / - buttons so the percentage
  // always matches the visible zoom level.
  document.addEventListener("click", function (event) {
    var t = event.target && event.target.closest ? event.target.closest("#zoom-in, #zoom-out") : null;
    if (!t || !document.getElementById("page-list")) return;
    event.preventDefault();
    event.stopPropagation();
    event.stopImmediatePropagation();
    zoomBy(t.id === "zoom-in" ? 0.25 : -0.25);
  }, true);

  // ---- pinch zoom ----
  var pinch = null;

  function distance(ts) {
    var dx = ts[0].clientX - ts[1].clientX;
    var dy = ts[0].clientY - ts[1].clientY;
    return Math.sqrt(dx * dx + dy * dy) || 1;
  }

  function midpoint(ts) {
    return { x: (ts[0].clientX + ts[1].clientX) / 2, y: (ts[0].clientY + ts[1].clientY) / 2 };
  }

  document.addEventListener("touchstart", function (event) {
    if (!document.querySelector("#page-list") || !event.touches || event.touches.length !== 2) return;
    applyView();
    var list = document.getElementById("page-list");
    if (!list) return;
    var rect = list.getBoundingClientRect();
    var mid = midpoint(event.touches);
    pinch = {
      dist: distance(event.touches),
      mid: mid,
      s: view.s,
      x: view.x,
      y: view.y,
      left: rect.left - view.x,
      top: rect.top - view.y,
      lx: (mid.x - (rect.left - view.x) - view.x) / view.s,
      ly: (mid.y - (rect.top - view.y) - view.y) / view.s
    };
    prevDefault = Math.abs(view.s - 1) < 0.02;
    event.preventDefault();
    event.stopPropagation();
    zoomBadge(true, view.s);
  }, { capture: true, passive: false });

  document.addEventListener("touchmove", function (event) {
    if (!pinch || !event.touches || event.touches.length !== 2) return;
    var list = document.getElementById("page-list");
    if (!list) { pinch = null; return; }
    event.preventDefault();
    event.stopPropagation();
    var ns = clamp(pinch.s * (distance(event.touches) / pinch.dist), 0.2, 6);
    var mid = midpoint(event.touches);
    if (Math.abs(ns - 1) < 0.06) {
      ns = 1;
      view = { s: 1, x: 0, y: 0 };
    } else {
      view = {
        s: ns,
        x: mid.x - pinch.left - ns * pinch.lx,
        y: mid.y - pinch.top - ns * pinch.ly
      };
    }
    applyView();
    defaultHaptic(ns);
    zoomBadge(true, ns);
  }, { capture: true, passive: false });

  function endPinch(event) {
    if (event.touches && event.touches.length < 2) {
      if (pinch && Math.abs(view.s - 1) < 0.08) {
        view = { s: 1, x: 0, y: 0 };
        applyView();
        defaultHaptic(1);
      }
      pinch = null;
      zoomBadge(false, view.s);
    }
  }
  document.addEventListener("touchend", endPinch, { capture: true, passive: false });
  document.addEventListener("touchcancel", endPinch, { capture: true, passive: false });

  // ---- Fit section: hide "All" ----
  function fitControls() {
    var buttons = document.querySelectorAll(".reader-settings button");
    for (var i = 0; i < buttons.length; i++) {
      var txt = (buttons[i].textContent || "").trim();
      if (txt !== "All") continue;
      var row = buttons[i].parentElement;
      if (!row) continue;
      buttons[i].style.display = "none";
      buttons[i].setAttribute("aria-hidden", "true");
      var siblings = row.querySelectorAll("button");
      for (var k = 0; k < siblings.length; k++) {
        if (siblings[k] !== buttons[i]) siblings[k].style.width = "50%";
      }
    }
  }

  // ---- Start reading button ----
  function decodePath(s) {
    try {
      s = s.replace(/-/g, "+").replace(/_/g, "/");
      while (s.length % 4) s += "=";
      return atob(s);
    } catch (_) { return null; }
  }

  function trimStart() {
    var old = document.getElementById(START_ID);
    if (old && old.parentNode) old.parentNode.removeChild(old);
  }

  function injectStart(m) {
    trimStart();
    var chapters = (m.chapters || []).filter(function (c) { return c && c.id; });
    if (!chapters.length) return;
    var anyRead = chapters.some(function (c) {
      var r = c.readProgress;
      return !!r && (!!r.at || !!r.isComplete || (typeof r.lastPage === "number" && r.lastPage >= 0));
    });
    if (anyRead) return;

    chapters.sort(function (a, b) { return (a.number - b.number) || (a.id - b.id); });
    var first = chapters[0];
    var buttons = Array.prototype.slice.call(document.querySelectorAll(".action-button"));
    var anchor = buttons.filter(function (b) {
      var t = (b.textContent || "").trim();
      return t === "Change Library" || t === "Add to Library";
    })[0] || buttons[0];
    if (!anchor) return;
    var row = anchor.parentElement;
    var existingRead = Array.prototype.slice.call(row.querySelectorAll(".action-button")).filter(function (b) {
      return (b.textContent || "").trim() === "Read";
    })[0];
    if (existingRead) existingRead.style.display = "none";

    var btn = document.createElement("button");
    btn.id = START_ID;
    btn.type = "button";
    btn.className = "action-button";
    btn.style.cssText = "display:flex;padding:0.5rem;margin-left:0.5rem;margin-top:0.5rem;margin-bottom:0.5rem;align-items:center;";
    btn.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" fill="currentColor" viewBox="0 0 20 20" class="icon-sm"><path fill-rule="evenodd" clip-rule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM9.555 7.168A1 1 0 008 8v4a1 1 0 001.555.832l3-2a1 1 0 000-1.664l-3-2z"></path></svg><span style="margin-left:0.5rem;">Start reading</span>';
    btn.addEventListener("click", function (event) {
      event.preventDefault();
      window.location.href = "/chapter/" + first.id + "#1";
    });
    row.insertBefore(btn, anchor.nextSibling);
  }

  function loadManga(key, sourceId, path) {
    if (loadingKey === key) return;
    loadingKey = key;
    var t = token();
    var query, variables;
    if (path !== null) {
      query = "query($sourceId: Int, $path: String) { mangaBySourcePath(sourceId: $sourceId, path: $path) { id chapters { id number readProgress { at lastPage isComplete } } } }";
      variables = { sourceId: sourceId, path: path };
    } else {
      query = "query($id: Int!) { manga(id: $id) { id chapters { id number readProgress { at lastPage isComplete } } } }";
      variables = { id: sourceId };
    }
    var headers = { "Content-Type": "application/json" };
    if (t) headers["Authorization"] = "Bearer " + t;
    fetch("/graphql", { method: "POST", headers: headers, body: JSON.stringify({ query: query, variables: variables }) })
      .then(function (r) { return r.json(); })
      .then(function (json) {
        loadingKey = null;
        if (routeKey !== key) return;
        var m = json && json.data && (json.data.manga || json.data.mangaBySourcePath);
        if (m) { mangaData = m; injectStart(m); }
      })
      .catch(function () { loadingKey = null; });
  }

  function tick() {
    fitControls();
    applyView();
    var match = /^\/manga\/(\d+)(?:\/([^/]+))?$/.exec(location.pathname);
    var key = match ? (match[2] ? "p:" + match[1] + ":" + match[2] : "m:" + match[1]) : null;
    if (!key) {
      if (routeKey !== null) {
        routeKey = null; mangaData = null; loadingKey = null; trimStart();
      }
      return;
    }
    if (key !== routeKey) {
      routeKey = key; mangaData = null; loadingKey = null; trimStart();
    }
    if (mangaData) {
      injectStart(mangaData);
    } else if (match[2]) {
      var decoded = decodePath(match[2]);
      if (decoded !== null) loadManga(key, parseInt(match[1], 10), decoded);
    } else {
      loadManga(key, parseInt(match[1], 10), null);
    }
  }

  setInterval(tick, 500);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
