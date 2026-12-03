/*
 * URL Shortener — vanilla JS, no build step.
 *
 * Backend contract (see ShortLinkController / GlobalExceptionHandler):
 *   POST /api/short-links  body: {"url": "...", "ttl": <seconds, optional>}
 *     201  → {code, shortUrl, originalUrl, createdAt, expiresAt|null}  (shortUrl is absolute)
 *     400  → RFC 7807 ProblemDetail {title:"Invalid Request", detail, errors[]}
 *   GET /r/{code}
 *     302  → redirects to the original URL (records a click event with Referer/User-Agent when present)
 *     404  → ProblemDetail {title:"Resource Not Found"} (unknown code)
 *     410  → ProblemDetail {title:"Link Expired", code:"LINK_EXPIRED"} (expired link)
 *   GET /api/short-links/{code}/stats
 *     200  → {code, totalClicks, lastClickedAt|null, clicksLast7Days}
 *     404  → ProblemDetail {title:"Resource Not Found"} (unknown code)
 *
 * The server response is the source of truth: the client only guards the
 * empty/whitespace case to save a round trip, then renders whatever the
 * API says, success or problem detail.
 */
(function () {
  "use strict";

  var API_URL = "/api/short-links";
  var COPIED_RESET_MS = 2500;

  var form = document.getElementById("shorten-form");
  var urlInput = document.getElementById("url-input");
  var ttlInput = document.getElementById("ttl-input");
  var submitButton = document.getElementById("submit-button");
  var resetButton = document.getElementById("reset-button");
  var formStatus = document.getElementById("form-status");
  var resultSection = document.getElementById("result-section");
  var resultHeading = document.getElementById("result-heading");
  var resultContent = document.getElementById("result-content");
  var errorRegion = document.getElementById("error-region");

  var copyResetTimer = null;

  var statsForm = document.getElementById("stats-form");
  var statsCodeInput = document.getElementById("stats-code-input");
  var statsButton = document.getElementById("stats-button");
  var statsStatus = document.getElementById("stats-status");
  var statsResult = document.getElementById("stats-result");

  /* ---- theme toggle ----
     The inline <head> script already seeded data-theme (and avoided a flash),
     so here we only wire the button and keep its pressed state in sync. */

  var themeToggle = document.getElementById("theme-toggle");

  function syncThemeToggle() {
    var dark = document.documentElement.getAttribute("data-theme") === "dark";
    themeToggle.setAttribute("aria-pressed", String(dark));
  }

  themeToggle.addEventListener("click", function () {
    var next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", next);
    try {
      localStorage.setItem("urlshortener-theme", next);
    } catch (e) { /* private mode etc. — theme just won't persist */ }
    syncThemeToggle();
  });
  syncThemeToggle();

  /* ---- recent links (localStorage only; the server keeps no history) ---- */

  var RECENT_KEY = "urlshortener-recent";
  var RECENT_MAX = 10;
  var recentSection = document.getElementById("recent-section");
  var recentList = document.getElementById("recent-list");
  var recentClear = document.getElementById("recent-clear");

  function loadRecent() {
    try {
      var parsed = JSON.parse(localStorage.getItem(RECENT_KEY));
      return Array.isArray(parsed) ? parsed : [];
    } catch (e) {
      return [];
    }
  }

  function saveRecent(items) {
    try {
      localStorage.setItem(RECENT_KEY, JSON.stringify(items));
    } catch (e) { /* storage full/blocked — history is best-effort */ }
  }

  function rememberLink(link) {
    var items = loadRecent().filter(function (item) {
      return item.code !== link.code;
    });
    items.unshift({
      code: link.code,
      shortUrl: link.shortUrl,
      originalUrl: link.originalUrl,
    });
    saveRecent(items.slice(0, RECENT_MAX));
    renderRecent();
  }

  function renderRecent() {
    var items = loadRecent();
    recentList.textContent = "";
    if (items.length === 0) {
      recentSection.hidden = true;
      return;
    }
    items.forEach(function (item) {
      var li = document.createElement("li");
      li.className = "recent-item";

      var codeLink = document.createElement("a");
      codeLink.className = "recent-code";
      codeLink.href = item.shortUrl;
      codeLink.rel = "noopener";
      codeLink.textContent = "/" + item.code;
      codeLink.title = item.originalUrl;

      var original = document.createElement("span");
      original.className = "recent-original truncate";
      original.textContent = item.originalUrl;
      original.title = item.originalUrl;

      var copyButton = document.createElement("button");
      copyButton.type = "button";
      copyButton.className = "button-secondary recent-copy";
      copyButton.textContent = "Copy";
      copyButton.addEventListener("click", function () {
        copyText(item.shortUrl, copyButton);
      });

      li.appendChild(codeLink);
      li.appendChild(original);
      li.appendChild(copyButton);
      recentList.appendChild(li);
    });
    recentSection.hidden = false;
  }

  recentClear.addEventListener("click", function () {
    saveRecent([]);
    renderRecent();
  });

  renderRecent();

  form.addEventListener("submit", function (event) {
    event.preventDefault();

    var url = urlInput.value.trim();
    if (!url) {
      showError("Please enter a URL to shorten.", [
        "The URL field is empty. Paste or type a full http(s) address, then try again.",
      ]);
      urlInput.focus();
      return;
    }

    clearCopyReset();
    hideResult();
    hideError();
    setLoading(true);

    // empty TTL = never expires; the server re-validates either way
    var ttl = ttlInput.value.trim();
    var payload = { url: url };
    if (ttl) {
      payload.ttl = Number(ttl);
    }

    fetch(API_URL, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/problem+json, application/json",
      },
      body: JSON.stringify(payload),
    })
      .then(function (response) {
        return parseBody(response).then(function (body) {
          if (response.ok && body && body.shortUrl) {
            showSuccess(body);
          } else if (body && (body.detail || body.title)) {
            showProblem(body, response.status);
          } else {
            showError("Unexpected server response (status " + response.status + ").", [
              "Please try again in a moment.",
            ]);
          }
        });
      })
      .catch(function () {
        // fetch rejects on network failure (or CORS) — the server never answered.
        showError("Could not reach the server.", [
          "Check your network connection and try again.",
        ]);
      })
      .finally(function () {
        setLoading(false);
        resetButton.hidden = false;
      });
  });

  statsForm.addEventListener("submit", function (event) {
    event.preventDefault();

    var code = statsCodeInput.value.trim();
    if (!code) {
      showError("Please enter a short code.", [
        "The code is the part after /r/ in your short link, e.g. aB3xK9m.",
      ]);
      statsCodeInput.focus();
      return;
    }

    hideError();
    statsResult.hidden = true;
    setStatsLoading(true);

    fetch(API_URL + "/" + encodeURIComponent(code) + "/stats", {
      headers: {
        Accept: "application/problem+json, application/json",
      },
    })
      .then(function (response) {
        return parseBody(response).then(function (body) {
          if (response.ok && body && typeof body.totalClicks === "number") {
            showStats(body);
          } else if (body && (body.detail || body.title)) {
            showProblem(body, response.status);
          } else {
            showError("Unexpected server response (status " + response.status + ").", [
              "Please try again in a moment.",
            ]);
          }
        });
      })
      .catch(function () {
        // fetch rejects on network failure (or CORS) — the server never answered.
        showError("Could not reach the server.", [
          "Check your network connection and try again.",
        ]);
      })
      .finally(function () {
        setStatsLoading(false);
      });
  });

  resetButton.addEventListener("click", function () {
    urlInput.value = "";
    ttlInput.value = "";
    clearCopyReset();
    hideResult();
    hideError();
    resetButton.hidden = true;
    urlInput.focus();
  });

  function parseBody(response) {
    return response.text().then(function (text) {
      if (!text) {
        return null;
      }
      try {
        return JSON.parse(text);
      } catch (e) {
        return null;
      }
    });
  }

  /* ---- states ---- */

  function setLoading(isLoading) {
    submitButton.disabled = isLoading;
    form.setAttribute("aria-busy", String(isLoading));
    formStatus.hidden = !isLoading; // role="status" announces "Shortening…"
  }

  function setStatsLoading(isLoading) {
    statsButton.disabled = isLoading;
    statsForm.setAttribute("aria-busy", String(isLoading));
    statsStatus.hidden = !isLoading; // role="status" announces "Loading stats…"
  }

  function showStats(stats) {
    hideError();
    statsResult.textContent = "";

    var grid = document.createElement("dl");
    grid.className = "stat-grid";
    grid.appendChild(statTile(String(stats.totalClicks), "Total clicks"));
    grid.appendChild(statTile(stats.lastClickedAt
      ? new Date(stats.lastClickedAt).toLocaleString()
      : "never clicked", "Last clicked"));
    grid.appendChild(statTile(String(stats.clicksLast7Days), "Last 7 days"));

    statsResult.appendChild(grid);
    statsResult.hidden = false; // aria-live="polite" announces the new content
  }

  // One metric tile. DOM order is label (dt) then value (dd) for screen
  // readers; flex order puts the big number on top visually.
  function statTile(value, label) {
    var tile = document.createElement("div");
    tile.className = "stat-tile";

    var dt = document.createElement("dt");
    dt.className = "stat-label";
    dt.textContent = label;

    var dd = document.createElement("dd");
    dd.className = "stat-value";
    dd.textContent = value;

    tile.appendChild(dt);
    tile.appendChild(dd);
    return tile;
  }

  function showSuccess(link) {
    hideError();
    resultContent.textContent = "";

    var shortAnchor = document.createElement("a");
    shortAnchor.id = "short-link";
    shortAnchor.className = "short-link";
    shortAnchor.href = link.shortUrl; // href IS the short URL
    shortAnchor.rel = "noopener";
    shortAnchor.textContent = link.shortUrl; // real, selectable link text

    var copyButton = document.createElement("button");
    copyButton.type = "button";
    copyButton.className = "button-secondary";
    copyButton.setAttribute("aria-label", "Copy short link to clipboard");
    copyButton.textContent = "Copy";
    copyButton.addEventListener("click", function () {
      copyToClipboard(link.shortUrl, copyButton);
    });

    var row = document.createElement("p");
    row.className = "result-row";
    row.appendChild(shortAnchor);
    row.appendChild(copyButton);

    var original = document.createElement("p");
    original.className = "original-row";
    var originalLabel = document.createElement("span");
    originalLabel.textContent = "Original: ";
    var originalValue = document.createElement("span");
    originalValue.className = "original-value truncate";
    originalValue.textContent = link.originalUrl; // full text stays in the DOM…
    originalValue.title = link.originalUrl;       // …and in the tooltip for mouse users
    original.appendChild(originalLabel);
    original.appendChild(originalValue);

    // polite live region for the copy confirmation (see copyToClipboard)
    var feedback = document.createElement("p");
    feedback.id = "copy-feedback";
    feedback.className = "copy-feedback";
    feedback.setAttribute("role", "status");
    feedback.setAttribute("aria-live", "polite");

    resultContent.appendChild(row);
    resultContent.appendChild(original);
    resultContent.appendChild(feedback);
    resultSection.hidden = false;

    // Pre-fill the stats box with the fresh code — one click from
    // "created" to "how is it doing" — and file it into local history.
    statsCodeInput.value = link.code;
    rememberLink(link);

    // Move keyboard and screen-reader focus to the freshly announced result.
    resultHeading.focus();
  }

  function copyToClipboard(text, button) {
    var feedback = document.getElementById("copy-feedback");
    var done = function () {
      button.textContent = "Copied";
      feedback.textContent = "Short link copied to clipboard.";
      clearCopyReset();
      copyResetTimer = window.setTimeout(function () {
        button.textContent = "Copy";
        feedback.textContent = "";
        copyResetTimer = null;
      }, COPIED_RESET_MS);
    };
    var fail = function () {
      feedback.textContent = "Copy failed — select the short link above and copy it manually.";
    };

    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(text).then(done, function () {
        if (fallbackCopy(text)) {
          done();
        } else {
          fail();
        }
      });
    } else if (fallbackCopy(text)) {
      done();
    } else {
      fail();
    }
  }

  function fallbackCopy(text) {
    var textarea = document.createElement("textarea");
    textarea.value = text;
    textarea.setAttribute("readonly", "");
    textarea.style.position = "absolute";
    textarea.style.left = "-9999px";
    document.body.appendChild(textarea);
    textarea.select();
    var ok = false;
    try {
      ok = document.execCommand("copy");
    } catch (e) {
      ok = false;
    }
    document.body.removeChild(textarea);
    return ok;
  }

  /* Copies and flips the given button's label to "Copied" briefly.
     Used where there is no dedicated feedback line (recent links). */
  function copyText(text, button) {
    var done = function () {
      button.textContent = "Copied";
      window.setTimeout(function () {
        button.textContent = "Copy";
      }, COPIED_RESET_MS);
    };
    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(text).then(done, function () {
        if (fallbackCopy(text)) {
          done();
        }
      });
    } else if (fallbackCopy(text)) {
      done();
    }
  }

  function showProblem(problem, status) {
    var detail = problem.detail || problem.title || "Request failed (status " + status + ").";
    var entries = Array.isArray(problem.errors) ? problem.errors.slice() : [];
    showError(detail, entries); // each "field: message" entry gets its own list item
  }

  function showError(detail, entries) {
    hideResult();
    errorRegion.textContent = "";

    var summary = document.createElement("p");
    summary.className = "error-summary";
    summary.textContent = detail;
    errorRegion.appendChild(summary);

    if (entries && entries.length > 0) {
      var list = document.createElement("ul");
      list.className = "error-list";
      entries.forEach(function (entry) {
        var item = document.createElement("li");
        item.textContent = String(entry);
        list.appendChild(item);
      });
      errorRegion.appendChild(list);
    }

    errorRegion.hidden = false; // aria-live="polite" announces the new content
  }

  function hideResult() {
    resultSection.hidden = true;
    resultContent.textContent = "";
  }

  function hideError() {
    errorRegion.hidden = true;
    errorRegion.textContent = "";
  }

  function clearCopyReset() {
    if (copyResetTimer !== null) {
      window.clearTimeout(copyResetTimer);
      copyResetTimer = null;
    }
  }
})();
