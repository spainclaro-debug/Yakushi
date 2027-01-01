/*
 * Bottom navigation reliability:
 *  - The Library tab used href="/", which triggers the app's Root redirect.
 *    Point it directly at the same destination (default category or
 *    /libraries) to avoid racing redirects during rapid menu switching.
 *  - Watch the last bottom-nav click and recover if a stale redirect wins.
 */
(function () {
  "use strict";
  var lastClick = null;

  function libraryTarget() {
    try {
      var s = JSON.parse(localStorage.getItem("settings:library") || "{}");
      var d = s && s.default_category;
      if (d && d.id !== undefined && d.id !== null) return "/library/" + d.id;
    } catch (_) {}
    return "/libraries";
  }

  function fixLibraryLinks() {
    var target = libraryTarget();
    var links = document.querySelectorAll(".bottombar a[href], .catalogue-bottom-nav a[href]");
    for (var i = 0; i < links.length; i++) {
      var a = links[i];
      var text = (a.textContent || "").trim();
      if (text === "Library") {
        if (a.getAttribute("href") !== target) a.setAttribute("href", target);
      }
    }
  }

  function sectionOf(path) {
    if (!path) return "";
    if (path === "/" || path.indexOf("/librar") === 0) return "library";
    return path.split("/")[1] || "";
  }

  document.addEventListener("click", function (event) {
    var a = event.target && event.target.closest ? event.target.closest(".bottombar a[href], .catalogue-bottom-nav a[href]") : null;
    if (!a) return;
    var href = a.getAttribute("href") || "/";
    var section = sectionOf(href);
    if (!section) return;
    var click = { href: href, section: section, at: Date.now() };
    lastClick = click;
    setTimeout(function () {
      if (lastClick !== click || Date.now() - click.at > 1500) return;
      if (sectionOf(location.pathname) !== section) location.href = href;
    }, 500);
  }, true);

  function tick() {
    fixLibraryLinks();
  }
  setInterval(tick, 500);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
