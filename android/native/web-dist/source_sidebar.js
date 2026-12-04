/*
 * Source sidebar + "Pinned only" filter.
 *
 * Fills the WASM sidebar from GraphQL so it remains reliable across SPA route
 * transitions. Large source IDs are extracted from raw JSON to preserve exact
 * values. Pinned ids and the filter state come from localStorage.
 */
(function () {
  "use strict";

  var QUERY = "query FetchSources { installedSources(checkUpdate: false) { id name version icon } }";
  var PINNED_KEY = "catalogue_list_pinned";
  var FILTER_KEY = "catalogue_sidebar_pinned_only";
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

  function pinnedIds() {
    var raw = "";
    try { raw = localStorage.getItem(PINNED_KEY) || ""; } catch (_) { return []; }
    var ids = [];
    var re = /(\d+)/g;
    var match;
    while ((match = re.exec(raw)) !== null) ids.push(match[1]);
    return ids;
  }

  function pinnedOnlyEnabled() {
    try { return localStorage.getItem(FILTER_KEY) === "1"; } catch (_) { return false; }
  }

  function setPinnedOnly(enabled) {
    try { localStorage.setItem(FILTER_KEY, enabled ? "1" : "0"); } catch (_) {}
  }

  function ensureToggle(list) {
    var sidebar = list.parentElement;
    if (!sidebar) return null;
    var existing = sidebar.querySelector(".source-pinned-toggle");
    if (existing) return existing.querySelector("input");
    var label = document.createElement("label");
    label.className = "source-pinned-toggle";
    var input = document.createElement("input");
    input.type = "checkbox";
    input.checked = pinnedOnlyEnabled();
    var text = document.createElement("span");
    text.textContent = "Pinned only";
    label.appendChild(input);
    label.appendChild(text);
    sidebar.insertBefore(label, list);
    input.addEventListener("change", function () {
      setPinnedOnly(input.checked);
      load();
    });
    return input;
  }

  function render(rawJson, sourceId) {
    var list = document.querySelector(".source-sidebar-list");
    if (!list) return;
    var toggleInput = ensureToggle(list);
    if (toggleInput) toggleInput.checked = pinnedOnlyEnabled();

    var entries = [];
    var re = /"id":(\d+),"name":("(?:\\.|[^"\\])*")/g;
    var match;
    while ((match = re.exec(rawJson)) !== null) {
      var name;
      try { name = JSON.parse(match[2]); } catch (_) { continue; }
      entries.push({ id: match[1], name: name });
    }
    if (!entries.length) return;
    entries.sort(function (a, b) { return a.name.localeCompare(b.name, undefined, { sensitivity: "base" }); });

    var onlyPinned = pinnedOnlyEnabled();
    var pinned = pinnedIds();
    if (onlyPinned) entries = entries.filter(function (s) { return pinned.indexOf(s.id) !== -1; });

    var key = sourceId + "|" + (onlyPinned ? "1" : "0") + "|" + pinned.join(",");
    if (list.dataset.jsKey === key) return;
    list.dataset.jsKey = key;
    list.textContent = "";

    if (!entries.length) {
      var empty = document.createElement("div");
      empty.className = "source-sidebar-empty-text";
      empty.textContent = onlyPinned ? "No pinned sources" : "No installed sources";
      list.appendChild(empty);
      return;
    }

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
      .catch(function () { /* WASM keeps trying; fail silently */ });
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
