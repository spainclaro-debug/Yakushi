/*
 * Keep the Library category tabs reflected in the URL.
 *
 * The tab strip changes the selected category in WASM state only, so the URL
 * stayed at /library (All). Opening a manga from a category and going back then
 * landed on All. This mirrors the selected tab into the URL with replaceState
 * so Back returns to the same category.
 */
(function () {
  "use strict";

  var QUERY = "{ getCategories { id name count } }";
  var SELECTED_KEY = "library_selected_category";
  var categories = null;

  function token() {
    var raw = "";
    try { raw = localStorage.getItem("token") || ""; } catch (_) { return ""; }
    if (!raw) return "";
    try {
      var parsed = JSON.parse(raw);
      if (typeof parsed === "string") return parsed;
    } catch (_) {}
    return raw.replace(/^"|"$/g, "");
  }

  function loadCategories() {
    var t = token();
    if (!t) return Promise.resolve();
    return fetch("/graphql", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": "Bearer " + t,
      },
      body: JSON.stringify({ query: QUERY }),
    })
      .then(function (r) { return r.json(); })
      .then(function (json) {
        var list = json && json.data && json.data.getCategories;
        if (Array.isArray(list)) categories = list;
      })
      .catch(function () { /* non-fatal */ });
  }

  function categoryIdForTab(tab) {
    if (!categories) return undefined;
    var label = (tab.textContent || "").trim();
    if (label === "All") return -1;
    var name = label.replace(/\s*\(\d+\)\s*$/, "").trim();
    for (var i = 0; i < categories.length; i++) {
      var c = categories[i];
      if ((c.name || "").trim() === name) {
        return c.id == null ? 0 : c.id;
      }
    }
    return undefined;
  }

  function URLForId(id) {
    if (id === -1) return "/library";
    return "/library/" + id;
  }

  function tabName(tab) {
    return ((tab.textContent || "").trim()).replace(/\s*\(\d+\)\s*$/, "").trim();
  }

  function rememberTab(tab) {
    try { localStorage.setItem(SELECTED_KEY, tabName(tab)); } catch (_) {}
  }

  // If the router returns to /library (All) after Back, re-select the category
  // the user was last viewing on this device.
  function hideEmptyDefault() {
    var tabs = document.querySelectorAll(".library-tab");
    for (var i = 0; i < tabs.length; i++) {
      var t = (tabs[i].textContent || "").trim();
      if (/^Default(?:\s*\(\d+\))?$/.test(t)) {
        var m = /\((\d+)\)\s*$/.exec(t);
        tabs[i].style.display = m && parseInt(m[1], 10) === 0 ? "none" : "";
      }
    }
  }

  function restoreSelectedTab() {
    hideEmptyDefault();
    if (location.pathname !== "/library") return;
    var saved = "";
    try { saved = localStorage.getItem(SELECTED_KEY) || ""; } catch (_) { return; }
    if (!saved || saved === "All") return;
    var tabs = document.querySelectorAll(".library-tab");
    for (var i = 0; i < tabs.length; i++) {
      var tab = tabs[i];
      if (tabName(tab) === saved) {
        if (!tab.classList.contains("active")) tab.click();
        return;
      }
    }
  }

  function onLibraryPath() {
    return /^\/library(?:\/|$)/.test(location.pathname);
  }

  function updateUrl(tab) {
    // A tab click may race with a rapid menu navigation; never rewrite the
    // URL after the router has already left the Library.
    if (!onLibraryPath()) return;
    var id = categoryIdForTab(tab);
    if (id === undefined) {
      loadCategories().then(function () {
        var retry = categoryIdForTab(tab);
        if (retry !== undefined && onLibraryPath()) {
          history.replaceState(history.state, "", URLForId(retry));
        }
      });
      return;
    }
    history.replaceState(history.state, "", URLForId(id));
  }

  document.addEventListener("click", function (event) {
    var tab = event.target && event.target.closest ? event.target.closest(".library-tab") : null;
    if (tab) {
      rememberTab(tab);
      // Let the WASM tab handler run first; it may replace the URL itself.
      // Update on the next tick so our category URL wins.
      setTimeout(function () { updateUrl(tab); }, 0);
    }
  }, true);

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", loadCategories);
  } else {
    loadCategories();
  }
  // Categories may finish loading after the script and after the first click.
  setInterval(loadCategories, 10000);
  setInterval(restoreSelectedTab, 600);
  window.addEventListener("popstate", function () { setTimeout(restoreSelectedTab, 50); });
})();
;(function () {
  if (document.getElementById('backup-btn-fix')) return;
  var s = document.createElement('style');
  s.id = 'backup-btn-fix';
  s.textContent = 'label:has(> #backup-file-input){' +
    'box-sizing:border-box!important;width:100%!important;' +
    'margin:0!important;padding:.5rem!important;' +
    'min-height:0!important;text-align:center!important}';
  document.head.appendChild(s);
})();
