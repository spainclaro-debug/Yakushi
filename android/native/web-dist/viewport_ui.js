/*
 * Real mobile/tablet browsers (not installed PWAs or the Android WebView):
 * fit the page to the dynamic viewport and keep the top bar in the browser's
 * visible area. Fixed top bars on iOS Safari can sit under the browser
 * toolbar until the page is scrolled; a sticky bar avoids that.
 */
(function () {
  "use strict";

  var ua = navigator.userAgent || "";
  var standalone = false;
  try {
    standalone =
      (window.matchMedia && window.matchMedia("(display-mode: standalone)").matches) ||
      window.navigator.standalone === true;
  } catch (_) {}
  var webview = /;\s*wv\)|\bwv\b|Yashi-Android|TanoshiApp/i.test(ua);
  if (standalone || webview) return;

  var root = document.documentElement;
  if (root.classList.contains("yakushi-browser")) return;
  root.classList.add("yakushi-browser");

  // Let the browser keep its own toolbar/status-bar area instead of extending
  // the layout viewport under it (installed PWAs keep viewport-fit=cover).
  var meta = document.querySelector('meta[name="viewport"]');
  if (meta) {
    meta.setAttribute("content", "width=device-width, initial-scale=1, maximum-scale=1, user-scalable=0");
  }

  var style = document.createElement("style");
  style.id = "yakushi-browser-viewport";
  style.textContent = [
    "html.yakushi-browser,html.yakushi-browser body{min-height:100vh;min-height:100dvh;}",
    "html.yakushi-browser .topbar{position:sticky!important;top:0!important;left:auto!important;right:auto!important;}",
    "html.yakushi-browser .topbar-spacing{display:none!important;}"
  ].join("\n");
  (document.head || root).appendChild(style);
})();
