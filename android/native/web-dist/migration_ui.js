/*
 * Migration dialog / catalogue migration-mode refinements.
 *
 *  - Sort the destination source list alphabetically.
 *  - Migration-mode banner "Cancel" returns to the source picker of the manga.
 *  - Topbar "X" in migration mode returns to the manga page being migrated.
 */
(function () {
  "use strict";

  var RETURN_KEY = "yakushi_migration_return";
  var REOPEN_KEY = "yakushi_migration_reopen";
  var SUCCESS_KEY = "yakushi_migration_success";
  var CLEN_KEY = "yakushi_migration_clen";
  var collator = null;
  try {
    collator = new Intl.Collator(undefined, { sensitivity: "base", numeric: true });
  } catch (_) {}

  function text(el) {
    return (el && el.textContent ? el.textContent : "").trim();
  }

  function store(key, value) {
    try { localStorage.setItem(key, value); } catch (_) {}
  }

  function load(key) {
    try { return localStorage.getItem(key) || ""; } catch (_) { return ""; }
  }

  function remove(key) {
    try { localStorage.removeItem(key); } catch (_) {}
  }

  function isMigrationDialog(dialog) {
    var kicker = dialog.querySelector(".context-dialog-kicker");
    return !!kicker && text(kicker).toLowerCase() === "migrate manga";
  }

  function sourceName(action) {
    var first = action.querySelector("span");
    return text(first || action);
  }

  function sortMigrationDialogs() {
    var dialogs = document.querySelectorAll(".context-dialog");
    for (var i = 0; i < dialogs.length; i++) {
      var dialog = dialogs[i];
      if (!isMigrationDialog(dialog)) continue;
      var actions = dialog.querySelector(".context-actions");
      if (!actions) continue;
      var items = [];
      for (var j = 0; j < actions.children.length; j++) {
        var child = actions.children[j];
        if (child.classList && child.classList.contains("context-action")) items.push(child);
      }
      if (items.length < 2) continue;
      var sorted = items.slice().sort(function (a, b) {
        var an = sourceName(a), bn = sourceName(b);
        if (collator) return collator.compare(an, bn);
        return an.toLowerCase() < bn.toLowerCase() ? -1 : an.toLowerCase() > bn.toLowerCase() ? 1 : 0;
      });
      var changed = false;
      for (var k = 0; k < items.length; k++) {
        if (items[k] !== sorted[k]) { changed = true; break; }
      }
      if (changed) {
        for (var m = 0; m < sorted.length; m++) actions.appendChild(sorted[m]);
      }
    }
  }

  function migrationModeActive() {
    var page = document.querySelector(".catalogue-page") || document.body;
    return /Migration mode/.test(text(page));
  }

  function findMigrateButton() {
    var buttons = document.querySelectorAll("button");
    for (var i = 0; i < buttons.length; i++) {
      if ((buttons[i].getAttribute("title") || "").toLowerCase() === "migrate manga") return buttons[i];
    }
    return null;
  }

  function buttonVisible(button) {
    if (!button) return false;
    if (button.disabled) return false;
    return button.offsetParent !== null || (button.getClientRects && button.getClientRects().length > 0);
  }

  function maybeReopenPicker() {
    if (load(REOPEN_KEY) !== "1") return;
    if (!/^\/manga\/\d+/.test(location.pathname)) return;
    var button = findMigrateButton();
    // The button exists before the manga detail arrives but is hidden while
    // the id is 0. Wait until it is visible so start_migration has the real
    // id/title and the new source search is populated.
    if (!buttonVisible(button)) return;
    remove(REOPEN_KEY);
    setTimeout(function () {
      // Give the manga page a moment to finish populating its title/source
      // signals before opening the picker; otherwise the migration title can
      // be captured as empty and the next source search comes up blank.
      if (buttonVisible(button)) button.click();
    }, 450);
  }

  function clearMigrationTracking() {
    remove(SUCCESS_KEY);
    remove(CLEN_KEY);
  }

  // After a successful migration the app lands on the new manga page. Strip
  // the migration catalogue and old manga entries from the Back path so Back
  // goes to the library/category the migration started from.
  function cleanupAfterMigrationSuccess() {
    if (load(SUCCESS_KEY) !== "pending") return;
    if (!/^\/manga\/\d+/.test(location.pathname)) return;
    var ret = load(RETURN_KEY) || "";
    if (!/^\/manga\/\d+/.test(ret)) { clearMigrationTracking(); return; }
    var targetHref = location.href;
    var cLen = parseInt(load(CLEN_KEY) || "0", 10);
    var diff = cLen > 0 ? history.length - cLen : 1;
    clearMigrationTracking();
    // pushed migration page -> go back 2 (to the old manga page); replaced ->
    // go back 1. Then replace that entry with the migrated manga so the Back
    // stack is library/category -> migrated manga.
    var steps = diff >= 1 ? 2 : 1;
    history.go(-steps);
    var tries = 0;
    function finish() {
      if (location.href !== targetHref) {
        location.replace(targetHref);
        return;
      }
      if (tries++ < 25) setTimeout(finish, 100);
    }
    setTimeout(finish, 150);
  }

  function returnToManga(reopenPicker) {
    var target = load(RETURN_KEY);
    if (!target || target.charAt(0) !== "/") target = "/library";
    if (reopenPicker && /^\/manga\/\d+/.test(target)) store(REOPEN_KEY, "1");
    else remove(REOPEN_KEY);
    // Drop the stale migration request so it can never re-trigger.
    remove("migration:state");
    clearMigrationTracking();

    // Prefer going back in the browser history: the manga page is the entry
    // immediately before the migration catalogue. This keeps the app's Back
    // stack clean (Back from the manga goes to the previous library page).
    // The migration catalogue is always pushed on top of the manga page, so
    // history.back() returns to that exact manga entry and removes the
    // migration page from the Back path (Back then goes to the library).
    if (history.length > 1) {
      history.back();
      setTimeout(function () {
        // Fallback when the previous entry was not the manga page.
        if (/^\/catalogue\//.test(location.pathname)) location.replace(target);
      }, 900);
    } else {
      location.replace(target);
    }
  }

  document.addEventListener("click", function (event) {
    var target = event.target;
    if (!target || !target.closest) return;

    // A confirmed migration will navigate to the new manga. Mark the success
    // so the next manga page can remove the migration/old-manga history entries.
    var confirm = target.closest("button, .context-action");
    var confirmText = text(confirm);
    if (
      confirm &&
      migrationModeActive() &&
      ((/confirm/i.test(confirmText) && /migrat/i.test(confirmText)) ||
        /^migrate$/i.test(confirmText))
    ) {
      store(SUCCESS_KEY, "pending");
      store(CLEN_KEY, String(history.length));
    }

    // Remember where to return when a migration destination source is chosen.
    var action = target.closest(".context-action");
    if (action) {
      var dialog = action.closest(".context-dialog");
      if (dialog && isMigrationDialog(dialog)) {
        store(RETURN_KEY, location.pathname + location.search);
      }
      return;
    }

    // Migration-mode banner "Cancel": back to the source picker.
    var bannerCancel = target.closest("button");
    if (bannerCancel && text(bannerCancel) === "Cancel") {
      var parent = bannerCancel.parentElement;
      if (parent && /Migration mode/.test(text(parent))) {
        event.preventDefault();
        event.stopPropagation();
        if (event.stopImmediatePropagation) event.stopImmediatePropagation();
        returnToManga(true);
        return;
      }
    }

    // Topbar "X" while in migration mode: back to the original manga page.
    var xButton = target.closest("#cancel");
    if (xButton && migrationModeActive()) {
      event.preventDefault();
      event.stopPropagation();
      if (event.stopImmediatePropagation) event.stopImmediatePropagation();
      returnToManga(false);
    }
  }, true);

  function tick() {
    sortMigrationDialogs();
    maybeReopenPicker();
    if (load(SUCCESS_KEY) === "pending" && /^\/manga\/\d+/.test(location.pathname)) {
      cleanupAfterMigrationSuccess();
    } else {
      if (load(SUCCESS_KEY) === "pending" && !/^\/catalogue\//.test(location.pathname)) {
        clearMigrationTracking();
      }
    }
  }

  try {
    var observer = new MutationObserver(function () { tick(); });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  } catch (_) {}
  setInterval(tick, 400);
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", tick);
  else tick();
})();
