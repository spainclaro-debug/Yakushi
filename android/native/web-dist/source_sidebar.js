/*
 * Source sidebar fallback.
 *
 * The WASM frontend owns the sidebar, but on some SPA transitions its installed
 * source query can be skipped. This small progressive-enhancement script fills
 * the same DOM from the same GraphQL endpoint. Source ids can exceed
 * Number.MAX_SAFE_INTEGER, so ids are extracted from the raw JSON text instead
 * of JSON.parse.
 */
(function () {
  "use strict";

  var QUERY = "query FetchSources { installedSources(checkUpdate: false) { id name version icon } }";
  var observer = null;

  function authToken() {
    var raw = "";
    try { raw = localStorage.getItem("token") || ""; } catch (_) { return ""; }
    if (!raw) return "";
    try {
      var parsed = JSON.parse(raw);
      if (typeof parsed === "string") return parsed;
    } catch (_) {}
    return raw.replace(/^"|"$/g, "");
  }

  function currentSourceId() {
    var match = location.pathname.match(/^\/catalogue\/(\d+)/);
    return match ? match[1] : "";
  }

  function render(rawJson, sourceId) {
    var list = document.querySelector(".source-sidebar-list");
    if (!list) return;
    if (list.dataset.jsSourceId === sourceId && list.children.length) return;

    var entries = [];
    var re = /"id":(\d+),"name":("(?:\\.|[^"\\])*")/g;
    var match;
    while ((match = re.exec(rawJson)) !== null) {
      var name;
      try { name = JSON.parse(match[2]); } catch (_) { continue; }
      entries.push({ id: match[1], name: name });
    }
    if (!entries.length) return;

    list.dataset.jsSourceId = sourceId;
    list.textContent = "";
    entries.forEach(function (source) {
      var button = document.createElement("button");
      button.className = "source-sidebar-item" + (source.id === sourceId ? " active" : "");
      button.title = source.name;
      button.type = "button";
      button.textContent = source.name;
      button.addEventListener("click", function () {
        window.location.href = "/catalogue/" + source.id;
      });
      list.appendChild(button);
    });
    var empty = document.querySelector(".source-sidebar-empty-text");
    if (empty) empty.textContent = "";
  }

  function load() {
    var sidebar = document.querySelector(".source-sidebar");
    if (!sidebar) return;
    var sourceId = currentSourceId();
    if (!sourceId) return;
    var token = authToken();
    if (!token) return;
    fetch("/graphql", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": "Bearer " + token
      },
      body: JSON.stringify({ query: QUERY })
    })
      .then(function (response) { return response.text(); })
      .then(function (text) { render(text, sourceId); })
      .catch(function () { /* WASM will keep trying; fail silently */ });
  }

  function schedule() {
    if (observer) return;
    observer = new MutationObserver(function () {
      if (document.querySelector(".source-sidebar-list")) load();
    });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", function () { schedule(); load(); });
  } else {
    schedule(); load();
  }
  window.addEventListener("popstate", load);
  setInterval(load, 2000);
})();
