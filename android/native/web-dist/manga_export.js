/* Manga page batch export: all/selected chapters as one PDF, or queue JPGs. */
(function () {
  "use strict";

  var active = false;
  var modal = null;
  var chapters = [];

  function isMangaPage() {
    return /^\/manga\/\d+/.test(location.pathname);
  }

  function token() {
    var raw = "";
    try { raw = localStorage.getItem("token") || ""; } catch (_) { return ""; }
    try { var parsed = JSON.parse(raw); if (typeof parsed === "string") return parsed; } catch (_) {}
    return raw.replace(/^"|"$/g, "");
  }

  async function gql(query, variables) {
    var headers = { "Content-Type": "application/json" };
    var t = token();
    if (t) headers.Authorization = "Bearer " + t;
    var response = await fetch("/graphql", {
      method: "POST",
      headers: headers,
      body: JSON.stringify({ query: query, variables: variables || {} })
    });
    var json = await response.json();
    if (json.errors && json.errors.length) throw new Error(json.errors[0].message);
    return json.data;
  }

  function collectChapters() {
    return Array.prototype.slice.call(
      document.querySelectorAll("li[data-chapter-id]")
    ).map(function (row) {
      return {
        id: row.getAttribute("data-chapter-id"),
        number: row.getAttribute("data-chapter-number") || "",
        title: row.getAttribute("data-chapter-title") || ""
      };
    });
  }

  function insertButton() {
    if (!isMangaPage()) return;
    if (document.getElementById("manga-download-all")) return;
    var read = Array.prototype.slice.call(document.querySelectorAll("button")).find(function (button) {
      return (button.textContent || "").trim() === "Read";
    });
    if (!read) return;
    var button = document.createElement("button");
    button.id = "manga-download-all";
    button.className = "action-button manga-download-icon";
    button.title = "Download manga";
    button.setAttribute("aria-label", "Download manga");
    button.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" fill="currentColor" viewBox="0 0 20 20" class="icon-sm"><path d="M10 2a1 1 0 011 1v8.586l2.293-2.293a1 1 0 111.414 1.414l-4 4a1 1 0 01-1.414 0l-4-4a1 1 0 111.414-1.414L9 11.586V3a1 1 0 011-1zm-6 14a1 1 0 100 2h12a1 1 0 100-2H4z"/></svg>';
    button.addEventListener("click", open);
    read.insertAdjacentElement("afterend", button);
  }

  function mangaTitle() {
    var titleNode = document.querySelector(".manga-title");
    var title = titleNode ? (titleNode.textContent || "") : "";
    title = title.replace(/[\\/:*?"<>|]+/g, " ").replace(/\s+/g, " ").trim();
    return title.slice(0, 120) || "manga";
  }

  function chapterNumberLabel(number) {
    var value = Number(number);
    if (!isFinite(value)) return "";
    return String(value).replace(/\.0$/, "");
  }

  function chapterSuffix(selected) {
    var numbers = selected
      .map(function (chapter) { return Number(chapter.number); })
      .filter(function (value) { return isFinite(value); })
      .sort(function (a, b) { return a - b; });
    if (!numbers.length) return "";
    if (numbers.length === 1) return "ch-" + chapterNumberLabel(numbers[0]);
    return "ch-" + chapterNumberLabel(numbers[0]) + " to " + chapterNumberLabel(numbers[numbers.length - 1]);
  }

  function pdfFileName(selected) {
    var suffix = chapterSuffix(selected);
    return mangaTitle() + (suffix ? " " + suffix : "") + ".pdf";
  }

  function open(forcedIds) {
    chapters = collectChapters();
    if (!chapters.length) { window.alert("No chapters found"); return; }
    var forced = null;
    if (forcedIds && forcedIds.length) {
      var wanted = {};
      forcedIds.forEach(function (id) { wanted[String(id)] = true; });
      forced = chapters.filter(function (chapter) { return wanted[String(chapter.id)]; });
      if (!forced.length) forced = null;
    }
    close();
    var max = chapters.length;
    var overlay = document.createElement("div");
    overlay.className = "manga-export-overlay";
    overlay.innerHTML =
      '<div class="manga-export-modal" role="dialog" aria-modal="true">' +
      '<div class="manga-export-head"><strong>Download manga</strong><button class="manga-export-close" aria-label="Close">×</button></div>' +
      '<div class="manga-export-formats">' +
      '<button class="manga-export-format active" data-format="pdf">PDF</button>' +
      '<button class="manga-export-format" data-format="jpg">JPG</button>' +
      '</div>' +
      '<div class="manga-export-range">' +
      '<label>From chapter <input id="manga-export-from" type="range" min="1" max="' + max + '" value="1"></label>' +
      '<label>To chapter <input id="manga-export-to" type="range" min="1" max="' + max + '" value="' + max + '"></label>' +
      '<div class="manga-export-caption" id="manga-export-caption"></div>' +
      '</div>' +
      '<p class="manga-export-note">PDF combines the selected chapters into one file. JPG queues each chapter for the normal image download.</p>' +
      '<div class="manga-export-status" id="manga-export-status"></div>' +
      '<button class="manga-export-start">Download</button>' +
      '</div>';
    document.body.appendChild(overlay);
    modal = overlay;
    if (forced) {
      var range = overlay.querySelector(".manga-export-range");
      if (range) range.style.display = "none";
      overlay.querySelector(".manga-export-head strong").textContent = "Download selected chapters";
      overlay.querySelector("#manga-export-status").textContent =
        forced.length + " chapter(s) selected · " + chapterSuffix(forced);
    }
    var from = overlay.querySelector("#manga-export-from");
    var to = overlay.querySelector("#manga-export-to");
    var format = "pdf";
    function updateCaption() {
      var a = Math.min(+from.value, +to.value);
      var b = Math.max(+from.value, +to.value);
      var ca = chapters[a - 1];
      var cb = chapters[b - 1];
      overlay.querySelector("#manga-export-caption").textContent =
        "Chapters " + (ca.number || a) + " – " + (cb.number || b) + " (" + (b - a + 1) + ")";
    }
    from.addEventListener("input", updateCaption);
    to.addEventListener("input", updateCaption);
    updateCaption();
    overlay.querySelector(".manga-export-close").addEventListener("click", close);
    overlay.addEventListener("click", function (event) {
      if (event.target === overlay) close();
    });
    Array.prototype.forEach.call(overlay.querySelectorAll(".manga-export-format"), function (button) {
      button.addEventListener("click", function () {
        format = button.getAttribute("data-format");
        Array.prototype.forEach.call(overlay.querySelectorAll(".manga-export-format"), function (b) {
          b.classList.toggle("active", b === button);
        });
      });
    });
    overlay.querySelector(".manga-export-start").addEventListener("click", async function () {
      var a = Math.min(+from.value, +to.value) - 1;
      var b = Math.max(+from.value, +to.value);
      var selected = (forced || chapters.slice(a, b)).slice().sort(function (a, b) {
        return Number(a.number) - Number(b.number);
      });
      var ids = selected.map(function (chapter) { return Number(chapter.id); });
      var status = overlay.querySelector("#manga-export-status");
      var start = overlay.querySelector(".manga-export-start");
      start.disabled = true;
      try {
        if (format === "jpg") {
          status.textContent = "Queueing " + ids.length + " chapter(s)…";
          await gql("mutation($ids:[Int!]!){downloadChapters(ids:$ids)}", { ids: ids });
          status.textContent = "Download queued. Chapters are saved by the server.";
          close();
        } else {
          var usedNative = await exportPdf(selected, status);
          if (usedNative) {
            // The native job continues in the background; progress is shown
            // in Settings -> Downloads Queue.
            close();
          } else {
            status.textContent = "PDF saved.";
          }
        }
      } catch (error) {
        status.textContent = "Failed: " + (error && error.message ? error.message : error);
      } finally {
        start.disabled = false;
      }
    });
  }

  function close() {
    if (modal && modal.parentNode) modal.parentNode.removeChild(modal);
    modal = null;
  }

  function loadImage(url) {
    return new Promise(function (resolve, reject) {
      var image = new Image();
      image.onload = function () { resolve(image); };
      image.onerror = function () { reject(new Error("Could not load page image")); };
      image.src = url;
    });
  }

  function canvasJpeg(image) {
    var canvas = document.createElement("canvas");
    canvas.width = image.naturalWidth || image.width;
    canvas.height = image.naturalHeight || image.height;
    var context = canvas.getContext("2d");
    context.fillStyle = "#fff";
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.drawImage(image, 0, 0);
    return canvas.toDataURL("image/jpeg", 0.86);
  }

  async function exportPdf(selected, status) {
    if (!window.jspdf || !window.jspdf.jsPDF) {
      throw new Error("PDF library is unavailable");
    }
    var ids = selected.map(function (chapter) { return Number(chapter.id); });
    var fileName = pdfFileName(selected);
    var pdf = new window.jspdf.jsPDF({ unit: "pt", format: "a4", orientation: "portrait", compress: true });
    var first = true;
    var pageW = 595.28;
    var pageH = 841.89;
    var done = 0;
    var total = 0;
    var chapterPages = [];
    for (var i = 0; i < ids.length; i++) {
      status.textContent = "Reading chapter " + (i + 1) + "/" + ids.length + "…";
      var data = await gql("query($id:Int){chapter(id:$id){pages source{id}}}", { id: ids[i] });
      var chapter = data && data.chapter;
      var pages = (chapter && chapter.pages) || [];
      var sourceId = chapter && chapter.source ? chapter.source.id : 0;
      chapterPages.push(pages.map(function (page) {
        return "/image/" + page + "?source_id=" + sourceId;
      }));
      total += pages.length;
    }
    var flatPages = [];
    chapterPages.forEach(function (pages) { flatPages = flatPages.concat(pages); });
    var absolutePages = flatPages.map(function (url) { return new URL(url, location.origin).href; });
    var nativeBridge = null;
    if (window.TanoshiApp && window.TanoshiApp.savePdfFromUrls) {
      nativeBridge = window.TanoshiApp;
    } else if (window.YashiAndroid && window.YashiAndroid.savePdfFromUrls) {
      nativeBridge = window.YashiAndroid;
    }
    if (nativeBridge) {
      status.textContent = "Generating PDF on device…";
      var response = nativeBridge.savePdfFromUrls(
        fileName,
        JSON.stringify(absolutePages)
      );
      if (response && String(response).indexOf("ERROR") === 0) {
        throw new Error(String(response).substring(6));
      }
      return true;
    }
    for (var c = 0; c < chapterPages.length; c++) {
      for (var p = 0; p < chapterPages[c].length; p++) {
        var url = chapterPages[c][p];
        done += 1;
        status.textContent = "Rendering page " + done + "/" + total + "…";
        var image = await loadImage(url);
        var dataUrl = canvasJpeg(image);
        if (!first) pdf.addPage();
        first = false;
        var scale = Math.min(pageW / image.naturalWidth, pageH / image.naturalHeight);
        var w = image.naturalWidth * scale;
        var h = image.naturalHeight * scale;
        pdf.addImage(dataUrl, "JPEG", (pageW - w) / 2, (pageH - h) / 2, w, h, undefined, "FAST");
      }
    }
    var blob = pdf.output("blob");
    await saveBlob(blob, fileName);
    return false;
  }

  function blobToBase64(blob) {
    return new Promise(function (resolve, reject) {
      var reader = new FileReader();
      reader.onload = function () {
        var result = String(reader.result || "");
        resolve(result.substring(result.indexOf(",") + 1));
      };
      reader.onerror = function () { reject(reader.error); };
      reader.readAsDataURL(blob);
    });
  }

  async function saveBlob(blob, name) {
    var base64 = await blobToBase64(blob);
    try {
      if (window.YashiAndroid && window.YashiAndroid.saveBinary) {
        window.YashiAndroid.saveBinary(base64, name, "application/pdf");
        return;
      }
      if (window.TanoshiApp && window.TanoshiApp.saveFile) {
        window.TanoshiApp.saveFile(name, "application/pdf", base64);
        return;
      }
    } catch (_) {}
    var url = URL.createObjectURL(blob);
    var anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = name;
    document.body.appendChild(anchor);
    anchor.click();
    document.body.removeChild(anchor);
    setTimeout(function () { URL.revokeObjectURL(url); }, 5000);
  }

  function tick() {
    if (!isMangaPage()) return;
    insertButton();
  }


  // -------------------------------------------------------------------
  // Local PDF export jobs shown on Settings -> Downloads Queue.
  // Native PDF generation reports progress through custom events, so the
  // job survives SPA navigation and can still be seen when the user opens
  // the queue page.
  // -------------------------------------------------------------------
  var PDF_JOBS_KEY = "yakushi_pdf_jobs";

  function readPdfJobs() {
    try {
      return JSON.parse(localStorage.getItem(PDF_JOBS_KEY) || "{}") || {};
    } catch (_) {
      return {};
    }
  }

  function writePdfJobs(jobs) {
    try { localStorage.setItem(PDF_JOBS_KEY, JSON.stringify(jobs)); } catch (_) {}
  }

  function updatePdfJob(detail, done) {
    if (!detail || !detail.name) return;
    var jobs = readPdfJobs();
    var current = Number(detail.current || 0);
    var total = Number(detail.total || 0);
    var existing = jobs[detail.name] || { name: detail.name, current: 0, total: total };
    existing.current = done ? (existing.total || current) : current;
    existing.total = total || existing.total || 0;
    existing.updated = Date.now();
    if (done) {
      existing.done = true;
      existing.ok = !!detail.ok;
      existing.path = detail.path || "";
      existing.error = detail.error || "";
    }
    jobs[detail.name] = existing;
    writePdfJobs(jobs);
    renderPdfJobs();
  }

  function cleanupPdfJobs() {
    var jobs = readPdfJobs();
    var changed = false;
    Object.keys(jobs).forEach(function (key) {
      if (jobs[key].done && Date.now() - (jobs[key].updated || 0) > 60000) {
        delete jobs[key];
        changed = true;
      }
    });
    if (changed) writePdfJobs(jobs);
  }

  function renderPdfJobs() {
    cleanupPdfJobs();
    var path = location.pathname.replace(/\/$/, "");
    var existingCard = document.getElementById("pdf-export-jobs");
    if (path !== "/settings/downloads-queue") {
      if (existingCard) existingCard.remove();
      return;
    }
    var content = document.querySelector(".settings-page .content");
    if (!content) return;
    var jobs = readPdfJobs();
    var keys = Object.keys(jobs);
    var existing = document.getElementById("pdf-export-jobs");
    if (!keys.length) {
      if (existing) existing.remove();
      return;
    }
    if (!existing) {
      existing = document.createElement("div");
      existing.id = "pdf-export-jobs";
      existing.className = "pdf-export-jobs";
      content.insertBefore(existing, content.firstChild);
    }
    existing.innerHTML = keys.map(function (key) {
      var job = jobs[key];
      var total = Number(job.total || 0);
      var current = Number(job.current || 0);
      var percent = total > 0 ? Math.min(100, Math.round((current / total) * 100)) : 0;
      var state = job.done
        ? (job.ok ? "Completed · " + (job.path || "saved")
          : (job.error === "Cancelled" ? "Cancelled" : "Failed: " + (job.error || "unknown error")))
        : (total > 0 && current >= total
          ? "Finalizing PDF… (" + total + " pages)"
          : "Exporting PDF · " + current + "/" + total + " pages");
      var cancel = job.done ? "" :
        '<button class="pdf-export-cancel" data-pdf-cancel="' + escapeHtml(job.name || "") + '">Cancel</button>';
      return '<div class="pdf-export-job">' +
        '<div class="pdf-export-job-head"><div class="pdf-export-job-title">' + escapeHtml(job.name || "PDF export") + '</div>' + cancel + '</div>' +
        '<div class="pdf-export-job-state">' + escapeHtml(state) + '</div>' +
        '<div class="pdf-export-job-track"><div class="pdf-export-job-bar" style="width:' + percent + '%"></div></div>' +
        '</div>';
    }).join("");
  }

  function escapeHtml(value) {
    return String(value).replace(/[&<>"']/g, function (ch) {
      return ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[ch];
    });
  }

  document.addEventListener("click", function (event) {
    var button = event.target && event.target.closest
      ? event.target.closest("[data-pdf-cancel]")
      : null;
    if (!button) return;
    event.preventDefault();
    event.stopPropagation();
    var name = button.getAttribute("data-pdf-cancel") || "";
    try {
      if (window.TanoshiApp && window.TanoshiApp.cancelPdfExport) {
        window.TanoshiApp.cancelPdfExport(name);
      } else if (window.YashiAndroid && window.YashiAndroid.cancelPdfExport) {
        window.YashiAndroid.cancelPdfExport();
      }
    } catch (_) {}
    button.disabled = true;
    button.textContent = "Cancelling…";
  });

  window.addEventListener("yakushi-pdf-progress", function (event) {
    updatePdfJob(event.detail || {}, false);
  });
  window.addEventListener("yakushi-pdf-done", function (event) {
    updatePdfJob(event.detail || {}, true);
  });
  setInterval(renderPdfJobs, 1000);

  window.addEventListener("yakushi-pdf-done", function (event) {
    var detail = event && event.detail ? event.detail : {};
    var status = modal && modal.querySelector("#manga-export-status");
    if (!status) return;
    status.textContent = detail.ok
      ? "PDF saved to " + (detail.path || "storage")
      : "Could not save PDF: " + (detail.error || "unknown error");
  });

  function openSelected() {
    var selected = Array.prototype.slice.call(
      document.querySelectorAll("#chapters li[data-chapter-id] input[type=checkbox]:checked")
    ).map(function (checkbox) {
      var row = checkbox.closest("li[data-chapter-id]");
      return row ? row.getAttribute("data-chapter-id") : null;
    }).filter(Boolean);
    if (!selected.length) {
      window.alert("Select at least one chapter first");
      return;
    }
    open(selected);
  }

  window.YakushiMangaExport = { open: open, openSelected: openSelected };

  function boot() {
    if (active) return;
    active = true;
    var observer = new MutationObserver(tick);
    observer.observe(document.documentElement, { childList: true, subtree: true });
    // The app is a SPA: the route can change without a full page load, so
    // re-check after pushState/replaceState as well as periodically.
    ["pushState", "replaceState"].forEach(function (name) {
      var original = history[name];
      if (typeof original !== "function") return;
      history[name] = function () {
        var result = original.apply(this, arguments);
        setTimeout(tick, 0);
        return result;
      };
    });
    window.addEventListener("popstate", tick);
    setInterval(tick, 800);
    tick();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", boot);
  } else {
    boot();
  }
})();
