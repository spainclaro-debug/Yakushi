/*
 * Recent source shortcut on the catalogue sources list. Only the most recently
 * opened source is shown, above the pinned sources section.
 */
(function () {
  "use strict";

  var KEY = "yakushi_last_source_id";

  function lastSourceId() {
    try { return localStorage.getItem(KEY) || ""; } catch (_) { return ""; }
  }

  function track() {
    var m = /^\/catalogue\/(\d+)(?:\/|$)/.exec(location.pathname);
    if (m) {
      try { localStorage.setItem(KEY, m[1]); } catch (_) {}
    }
  }

  function sourceList() {
    var lists = document.querySelectorAll("ul.content.list");
    for (var i = 0; i < lists.length; i++) {
      if (lists[i].querySelector("a.source-item")) return lists[i];
    }
    return null;
  }

  function removeRecent() {
    var oldH = document.querySelectorAll(".yakushi-recent-heading");
    for (var i = 0; i < oldH.length; i++) oldH[i].remove();
    var oldR = document.querySelectorAll(".yakushi-recent-item");
    for (var j = 0; j < oldR.length; j++) oldR[j].remove();
  }

  function render() {
    if (location.pathname !== "/catalogue") { removeRecent(); return; }
    var list = sourceList();
    if (!list) { removeRecent(); return; }
    var id = lastSourceId();
    var row = null;
    if (id) {
      var rows = list.querySelectorAll("li.list-item");
      for (var i = 0; i < rows.length; i++) {
        if (rows[i].classList.contains("yakushi-recent-item")) continue;
        var a = rows[i].querySelector("a.source-item");
        if (a && new RegExp("^/catalogue/" + id + "(?:/|\\?|$)").test(a.getAttribute("href") || "")) {
          row = rows[i];
          break;
        }
      }
    }
    var existing = list.querySelector(".yakushi-recent-item");
    if (row && existing && existing.getAttribute("data-source-id") === id) return;
    removeRecent();
    if (!id || !row) return;

    var heading = document.createElement("span");
    heading.className = "yakushi-recent-heading";
    heading.style.margin = "0.5rem";
    heading.textContent = "Recent";

    var item = row.cloneNode(true);
    item.classList.add("yakushi-recent-item");
    item.setAttribute("data-source-id", id);
    var pin = item.querySelector(".source-pin");
    if (pin) pin.remove();
    list.insertBefore(heading, list.firstChild);
    list.insertBefore(item, heading.nextSibling);
  }

  function tick() {
    track();
    render();
  }

  document.addEventListener("click", function (event) {
    var a = event.target && event.target.closest ? event.target.closest("a.source-item[href]") : null;
    if (!a) return;
    var m = /^\/catalogue\/(\d+)(?:\/|$)/.exec(a.getAttribute("href") || "");
    if (m) {
      try { localStorage.setItem(KEY, m[1]); } catch (_) {}
    }
  }, true);

  setInterval(tick, 500);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
