(() => {
  "use strict";

  const SVG_NS = "http://www.w3.org/2000/svg";
  const STREAM_DOWNLOAD_LIMIT_BYTES = 40 * 1024 * 1024; // 40 MB client Blob limit; larger uses direct native stream
  const TEXT_PREVIEW_MAX_BYTES = 512 * 1024; // 512 KB cap for inline text/log/JSON previews
  const MAX_CONCURRENT_UPLOADS = 3;
  const MAX_TEXT_LENGTH = 50000;
  const URL_REGEX = /https?:\/\/[^\s<>"'`]+/gi;

  const state = {
    sessionToken: null,
    pollTimer: null,
    status: {
      running: false,
      deviceName: "Android Host",
      interfaceMode: "FILE_SHARING",
      wsRunning: false,
      wsPort: null,
      maxUploadMb: 512,
      maxUploadBytes: 512 * 1024 * 1024,
      requireUploadApproval: false,
    },
    files: [],
    selectedFileIds: new Set(),
    texts: [],
    serverTransfers: [],
    localTransfers: new Map(), // id -> local transfer object
    uploadQueue: [],
    activeUploadCount: 0,
    dismissedTransferIds: new Set(),
    lastFilesKey: "",
    lastTextsKey: "",
    lastTransfersKey: "",
    seenFileIds: new Set(),
    seenTextIds: new Set(),
    fileFilter: "ALL",
    searchQuery: "",
    activePreviewFile: null,
    activePreviewBlobUrl: null,
  };

  const els = {
    fileSharingRoot: document.getElementById("file-sharing-root"),
    chatRoot: document.getElementById("chat-root"),
    authGate: document.getElementById("auth-gate"),
    authForm: document.getElementById("auth-form"),
    tokenInput: document.getElementById("token-input"),
    authError: document.getElementById("auth-error"),
    hostDeviceName: document.getElementById("host-device-name"),
    limitPill: document.getElementById("limit-pill"),
    statusPill: document.getElementById("status-pill"),
    statusText: document.getElementById("status-text"),
    refreshBtn: document.getElementById("refresh-btn"),
    globalError: document.getElementById("global-error"),
    approvalBadge: document.getElementById("approval-badge"),
    dropzone: document.getElementById("dropzone"),
    fileInput: document.getElementById("file-input"),
    uploadBtn: document.getElementById("upload-btn"),
    transfersCard: document.getElementById("transfers-card"),
    transfersList: document.getElementById("transfers-list"),
    clearTransfersBtn: document.getElementById("clear-transfers-btn"),
    filesCount: document.getElementById("files-count"),
    downloadAllBtn: document.getElementById("download-all-btn"),
    deleteAllBtn: document.getElementById("delete-all-btn"),
    selectionBar: document.getElementById("selection-bar"),
    selectAllBtn: document.getElementById("select-all-btn"),
    selectionCount: document.getElementById("selection-count"),
    downloadSelectedBtn: document.getElementById("download-selected-btn"),
    clearSelectionBtn: document.getElementById("clear-selection-btn"),
    fileSearch: document.getElementById("file-search"),
    clearSearchBtn: document.getElementById("clear-search-btn"),
    filesList: document.getElementById("files-list"),
    filesEmpty: document.getElementById("files-empty"),
    filesEmptyTitle: document.getElementById("files-empty-title"),
    textsCount: document.getElementById("texts-count"),
    textForm: document.getElementById("text-form"),
    textInput: document.getElementById("text-input"),
    textCharCount: document.getElementById("text-char-count"),
    sendTextBtn: document.getElementById("send-text-btn"),
    textsList: document.getElementById("texts-list"),
    textsEmpty: document.getElementById("texts-empty"),
    previewModal: document.getElementById("preview-modal"),
    previewTitle: document.getElementById("preview-title"),
    previewMeta: document.getElementById("preview-meta"),
    previewOpenLink: document.getElementById("preview-open-link"),
    previewDownloadBtn: document.getElementById("preview-download-btn"),
    previewCloseBtn: document.getElementById("preview-close-btn"),
    previewBody: document.getElementById("preview-body"),
    toastContainer: document.getElementById("toast-container"),
  };

  function generateId() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      try {
        return window.crypto.randomUUID();
      } catch (_) {}
    }
    return `tr-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
  }

  function formatBytes(bytes) {
    const val = Number(bytes) || 0;
    if (val < 1024) return `${val} B`;
    if (val < 1024 * 1024) return `${(val / 1024).toFixed(1)} KB`;
    if (val < 1024 * 1024 * 1024) return `${(val / (1024 * 1024)).toFixed(1)} MB`;
    return `${(val / (1024 * 1024 * 1024)).toFixed(2)} GB`;
  }

  function formatSpeed(bps) {
    const val = Number(bps) || 0;
    if (val <= 0) return "";
    return `${formatBytes(val)}/s`;
  }

  function formatTime(ms) {
    if (!ms) return "";
    try {
      return new Date(ms).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
    } catch (_) {
      return "";
    }
  }

  function getFileTypeLabel(file) {
    const name = file.name || "";
    const dot = name.lastIndexOf(".");
    if (dot > 0 && dot < name.length - 1) {
      return name.slice(dot + 1).toUpperCase().slice(0, 8);
    }
    const mime = (file.mimeType || "").split(";")[0];
    if (mime.includes("/")) return mime.split("/")[1].toUpperCase().slice(0, 10);
    return "FILE";
  }

  function createSvg(paths, viewBox = "0 0 24 24") {
    const svg = document.createElementNS(SVG_NS, "svg");
    svg.setAttribute("viewBox", viewBox);
    svg.setAttribute("fill", "none");
    svg.setAttribute("stroke", "currentColor");
    svg.setAttribute("stroke-width", "2");
    svg.setAttribute("stroke-linecap", "round");
    svg.setAttribute("stroke-linejoin", "round");
    svg.setAttribute("aria-hidden", "true");
    for (const def of paths) {
      const el = document.createElementNS(SVG_NS, def.tag);
      for (const [k, v] of Object.entries(def.attrs)) {
        el.setAttribute(k, v);
      }
      svg.appendChild(el);
    }
    return svg;
  }

  const ICONS = {
    image: () => createSvg([
      { tag: "rect", attrs: { x: "3", y: "3", width: "18", height: "18", rx: "2", ry: "2" } },
      { tag: "circle", attrs: { cx: "8.5", cy: "8.5", r: "1.5" } },
      { tag: "polyline", attrs: { points: "21 15 16 10 5 21" } },
    ]),
    video: () => createSvg([
      { tag: "polygon", attrs: { points: "23 7 16 12 23 17 23 7" } },
      { tag: "rect", attrs: { x: "1", y: "5", width: "15", height: "14", rx: "2", ry: "2" } },
    ]),
    audio: () => createSvg([
      { tag: "path", attrs: { d: "M9 18V5l12-2v13" } },
      { tag: "circle", attrs: { cx: "6", cy: "18", r: "3" } },
      { tag: "circle", attrs: { cx: "18", cy: "16", r: "3" } },
    ]),
    archive: () => createSvg([
      { tag: "path", attrs: { d: "M21 8v13H3V8" } },
      { tag: "path", attrs: { d: "M1 3h22v5H1z" } },
      { tag: "path", attrs: { d: "M10 12h4" } },
    ]),
    doc: () => createSvg([
      { tag: "path", attrs: { d: "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" } },
      { tag: "polyline", attrs: { points: "14 2 14 8 20 8" } },
      { tag: "line", attrs: { x1: "16", y1: "13", x2: "8", y2: "13" } },
      { tag: "line", attrs: { x1: "16", y1: "17", x2: "8", y2: "17" } },
    ]),
    file: () => createSvg([
      { tag: "path", attrs: { d: "M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z" } },
      { tag: "polyline", attrs: { points: "13 2 13 9 20 9" } },
    ]),
    eye: () => createSvg([
      { tag: "path", attrs: { d: "M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" } },
      { tag: "circle", attrs: { cx: "12", cy: "12", r: "3" } },
    ]),
    download: () => createSvg([
      { tag: "path", attrs: { d: "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" } },
      { tag: "polyline", attrs: { points: "7 10 12 15 17 10" } },
      { tag: "line", attrs: { x1: "12", y1: "15", x2: "12", y2: "3" } },
    ]),
    trash: () => createSvg([
      { tag: "polyline", attrs: { points: "3 6 5 6 21 6" } },
      { tag: "path", attrs: { d: "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2" } },
    ]),
    copy: () => createSvg([
      { tag: "rect", attrs: { x: "9", y: "9", width: "13", height: "13", rx: "2", ry: "2" } },
      { tag: "path", attrs: { d: "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" } },
    ]),
    close: () => createSvg([
      { tag: "line", attrs: { x1: "18", y1: "6", x2: "6", y2: "18" } },
      { tag: "line", attrs: { x1: "6", y1: "6", x2: "18", y2: "18" } },
    ]),
    retry: () => createSvg([
      { tag: "polyline", attrs: { points: "23 4 23 10 17 10" } },
      { tag: "path", attrs: { d: "M20.49 15a9 9 0 1 1-2.12-9.36L23 10" } },
    ]),
    uploadArrow: () => createSvg([
      { tag: "line", attrs: { x1: "12", y1: "19", x2: "12", y2: "5" } },
      { tag: "polyline", attrs: { points: "5 12 12 5 19 12" } },
    ]),
    downloadArrow: () => createSvg([
      { tag: "line", attrs: { x1: "12", y1: "5", x2: "12", y2: "19" } },
      { tag: "polyline", attrs: { points: "19 12 12 19 5 12" } },
    ]),
  };

  function fileIconForItem(file) {
    const mime = (file.mimeType || "").toLowerCase();
    const name = (file.name || "").toLowerCase();
    if (mime.startsWith("image/")) return ICONS.image();
    if (mime.startsWith("video/")) return ICONS.video();
    if (mime.startsWith("audio/")) return ICONS.audio();
    if (
      mime.includes("zip") ||
      mime.includes("tar") ||
      mime.includes("gzip") ||
      mime.includes("7z") ||
      mime.includes("rar") ||
      /\.(zip|7z|tar|gz|rar)$/i.test(name)
    ) {
      return ICONS.archive();
    }
    if (
      mime.startsWith("text/") ||
      mime === "application/pdf" ||
      mime.includes("json") ||
      mime.includes("word") ||
      mime.includes("excel") ||
      mime.includes("powerpoint")
    ) {
      return ICONS.doc();
    }
    return ICONS.file();
  }

  function showToast(message, variant = "info") {
    const toast = document.createElement("div");
    toast.className = `toast ${variant}`;
    toast.textContent = message;
    els.toastContainer.appendChild(toast);
    setTimeout(() => {
      toast.classList.add("toast-out");
      setTimeout(() => toast.remove(), 220);
    }, 2950);
  }

  function setGlobalError(msg) {
    if (!msg) {
      els.globalError.classList.add("hidden");
      els.globalError.textContent = "";
      return;
    }
    els.globalError.textContent = msg;
    els.globalError.classList.remove("hidden");
  }

  function setStatus(online) {
    els.statusPill.className = `pill ${online ? "pill-online" : "pill-offline"}`;
    els.statusText.textContent = online ? "Connected" : "Disconnected";
  }

  function showAuthGate(msg = "") {
    els.authGate.classList.remove("hidden");
    if (msg) {
      els.authError.textContent = msg;
      els.authError.classList.remove("hidden");
    } else {
      els.authError.classList.add("hidden");
      els.authError.textContent = "";
    }
  }

  function hideAuthGate() {
    els.authGate.classList.add("hidden");
    els.authError.classList.add("hidden");
  }

  function authHeaders(extra = {}) {
    const headers = Object.assign({}, extra);
    if (state.sessionToken) {
      headers["X-Session-Token"] = state.sessionToken;
    }
    return headers;
  }

  function withQueryParam(url, key, value) {
    if (value === undefined || value === null || value === "") return url;
    const sep = url.includes("?") ? "&" : "?";
    return `${url}${sep}${encodeURIComponent(key)}=${encodeURIComponent(value)}`;
  }

  function withTokenParam(url) {
    return state.sessionToken ? withQueryParam(url, "token", state.sessionToken) : url;
  }

  async function apiFetch(url, options = {}) {
    const opts = Object.assign({}, options, {
      credentials: "same-origin",
      headers: authHeaders(options.headers || {}),
    });
    const res = await fetch(url, opts);
    if (res.status === 401) {
      state.sessionToken = null;
      setStatus(false);
      showAuthGate("Session expired");
      const authErr = new Error("Session expired");
      authErr.isAuthError = true;
      throw authErr;
    }
    if (res.status === 403) {
      const payload = await res.json().catch(() => ({}));
      const msg = payload.error || "Access denied by host";
      const forbiddenErr = new Error(msg);
      forbiddenErr.isForbidden = true;
      throw forbiddenErr;
    }
    return res;
  }

  async function copyTextSafe(text) {
    if (navigator.clipboard && typeof navigator.clipboard.writeText === "function" && window.isSecureContext) {
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch (_) {}
    }
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.top = "-9999px";
    ta.style.left = "-9999px";
    document.body.appendChild(ta);
    ta.focus();
    ta.select();
    let ok = false;
    try {
      ok = document.execCommand("copy");
    } catch (_) {
      ok = false;
    }
    ta.remove();
    return ok;
  }

  async function authenticate(token) {
    const res = await fetch("/api/auth/session", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token }),
    });
    if (!res.ok) {
      const err = await res.json().catch(() => ({}));
      throw new Error(err.error || "Invalid token");
    }
    const data = await res.json();
    state.sessionToken = data.sessionToken;
    hideAuthGate();
  }

  async function fetchAllData() {
    try {
      const [statusRes, filesRes, textRes, transfersRes] = await Promise.all([
        apiFetch("/api/status"),
        apiFetch("/api/files"),
        apiFetch("/api/text"),
        apiFetch("/api/transfers"),
      ]);

      if (!statusRes.ok) throw new Error("Server unavailable");
      const statusData = await statusRes.json();
      state.status = statusData;
      applyInterfaceMode(statusData.interfaceMode || "FILE_SHARING", statusData);
      setStatus(Boolean(statusData.running));
      setGlobalError("");
      els.hostDeviceName.textContent = statusData.deviceName || "Android Host";
      els.limitPill.textContent = `Max ${statusData.maxUploadMb || 512} MB`;
      els.approvalBadge.classList.toggle("hidden", !statusData.requireUploadApproval);

      if (filesRes.ok) {
        const filesData = await filesRes.json();
        const nextFiles = Array.isArray(filesData.files) ? filesData.files : [];
        const nextKey = JSON.stringify(nextFiles);
        if (nextKey !== state.lastFilesKey) {
          state.lastFilesKey = nextKey;
          state.files = nextFiles;
          const validIds = new Set(nextFiles.map((f) => f.id));
          for (const selId of state.selectedFileIds) {
            if (!validIds.has(selId)) state.selectedFileIds.delete(selId);
          }
          renderFiles();
        }
      }
      if (textRes.ok) {
        const textData = await textRes.json();
        const nextTexts = Array.isArray(textData.items) ? textData.items : [];
        const nextKey = JSON.stringify(nextTexts);
        if (nextKey !== state.lastTextsKey) {
          state.lastTextsKey = nextKey;
          state.texts = nextTexts;
          renderTexts();
        }
      }
      if (transfersRes.ok) {
        const trData = await transfersRes.json();
        const nextTransfers = Array.isArray(trData.transfers) ? trData.transfers : [];
        const nextKey = JSON.stringify(nextTransfers);
        if (nextKey !== state.lastTransfersKey) {
          state.lastTransfersKey = nextKey;
          state.serverTransfers = nextTransfers;
          renderTransfers();
        }
      }
    } catch (err) {
      if (err && err.isAuthError) return;
      setStatus(false);
      if (err && err.isForbidden) {
        setGlobalError(err.message);
      } else {
        setGlobalError("Unable to reach LocalShare host");
      }
    }
  }

  function makeIconButton(iconNode, label, onClick, extraClass = "") {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = extraClass ? `icon-btn ${extraClass}` : "icon-btn";
    btn.title = label;
    btn.setAttribute("aria-label", label);
    btn.appendChild(iconNode);
    btn.addEventListener("click", onClick);
    return btn;
  }

  function getFilteredFiles() {
    const needle = state.searchQuery.trim().toLowerCase();
    return state.files.filter((file) => {
      const matchesFilter = state.fileFilter === "ALL" || file.origin === state.fileFilter;
      const matchesQuery = !needle || (file.name || "").toLowerCase().includes(needle);
      return matchesFilter && matchesQuery;
    });
  }

  function updateSelectionUi(filteredFiles) {
    const count = state.selectedFileIds.size;
    els.selectionBar.classList.toggle("hidden", count === 0);
    els.selectionCount.textContent = `${count} selected`;
    const allFilteredSelected = filteredFiles.length > 0 && filteredFiles.every((f) => state.selectedFileIds.has(f.id));
    els.selectAllBtn.textContent = allFilteredSelected ? "Deselect all" : "Select all";
    const hasFiltered = filteredFiles.length > 0;
    els.downloadAllBtn.classList.toggle("hidden", !hasFiltered);
    els.deleteAllBtn.classList.toggle("hidden", !hasFiltered);
  }

  function renderFiles() {
    const filtered = getFilteredFiles();
    els.filesCount.textContent = String(state.files.length);
    updateSelectionUi(filtered);

    if (filtered.length === 0) {
      els.filesList.replaceChildren();
      els.filesEmptyTitle.textContent = state.searchQuery.trim() ? "No matching files" : "No files shared";
      els.filesEmpty.classList.remove("hidden");
      return;
    }

    els.filesEmpty.classList.add("hidden");
    const frag = document.createDocumentFragment();

    filtered.forEach((file, idx) => {
      const isSelected = state.selectedFileIds.has(file.id);
      const isNewItem = !state.seenFileIds.has(file.id);
      state.seenFileIds.add(file.id);
      const card = document.createElement("div");
      card.className = `item-card${isSelected ? " selected" : ""}${isNewItem ? " item-enter" : ""}`;
      if (isNewItem && idx < 8) {
        card.style.animationDelay = `${idx * 24}ms`;
      }

      const row = document.createElement("div");
      row.className = "file-row";

      const checkLabel = document.createElement("label");
      checkLabel.className = "file-check-label";
      const checkbox = document.createElement("input");
      checkbox.type = "checkbox";
      checkbox.className = "file-check";
      checkbox.checked = isSelected;
      checkbox.setAttribute("aria-label", `Select ${file.name || "file"}`);
      checkbox.addEventListener("change", () => {
        if (checkbox.checked) {
          state.selectedFileIds.add(file.id);
        } else {
          state.selectedFileIds.delete(file.id);
        }
        card.classList.toggle("selected", checkbox.checked);
        updateSelectionUi(getFilteredFiles());
      });
      checkLabel.appendChild(checkbox);

      const typeBox = document.createElement("div");
      typeBox.className = "file-type-icon";
      typeBox.style.cursor = "pointer";
      typeBox.title = "Open file";
      typeBox.appendChild(fileIconForItem(file));
      typeBox.addEventListener("click", () => openPreview(file));

      const info = document.createElement("div");
      info.className = "file-info";
      info.style.cursor = "pointer";
      info.setAttribute("role", "button");
      info.tabIndex = 0;
      info.addEventListener("click", () => openPreview(file));
      info.addEventListener("keydown", (e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          openPreview(file);
        }
      });

      const nameEl = document.createElement("div");
      nameEl.className = "file-name";
      nameEl.textContent = file.name || "Shared file";
      nameEl.title = file.name || "";

      const metaEl = document.createElement("div");
      metaEl.className = "file-meta";
      const originLabel = file.origin === "HOST_SHARED" ? "Host" : "Uploaded";
      const typeLabel = getFileTypeLabel(file);
      const timeLabel = formatTime(file.addedAtMs);
      metaEl.textContent = `${formatBytes(file.sizeBytes)} • ${typeLabel} • ${originLabel}${timeLabel ? ` • ${timeLabel}` : ""}`;

      info.append(nameEl, metaEl);

      const actions = document.createElement("div");
      actions.className = "action-group";

      if (file.previewable) {
        actions.appendChild(
          makeIconButton(ICONS.eye(), "Preview", () => openPreview(file))
        );
      }

      actions.appendChild(
        makeIconButton(ICONS.download(), "Download", () => startDownload(file))
      );

      actions.appendChild(
        makeIconButton(ICONS.trash(), "Delete", () => deleteFile(file), "danger")
      );

      row.append(checkLabel, typeBox, info, actions);
      card.appendChild(row);
      frag.appendChild(card);
    });

    els.filesList.replaceChildren(frag);
  }

  function renderSafeTextContent(container, text) {
    container.replaceChildren();
    let lastIndex = 0;
    URL_REGEX.lastIndex = 0;
    let match;
    while ((match = URL_REGEX.exec(text)) !== null) {
      if (match.index > lastIndex) {
        container.appendChild(document.createTextNode(text.slice(lastIndex, match.index)));
      }
      let rawUrl = match[0];
      let trailing = "";
      while (/[.,;:!?)]$/.test(rawUrl)) {
        if (rawUrl.endsWith(")") && (rawUrl.match(/\(/g) || []).length >= (rawUrl.match(/\)/g) || []).length) {
          break;
        }
        trailing = rawUrl.slice(-1) + trailing;
        rawUrl = rawUrl.slice(0, -1);
      }
      let validHref = null;
      try {
        const parsed = new URL(rawUrl);
        if (parsed.protocol === "http:" || parsed.protocol === "https:") {
          validHref = parsed.href;
        }
      } catch (_) {}

      if (validHref) {
        const anchor = document.createElement("a");
        anchor.className = "text-inline-link";
        anchor.href = validHref;
        anchor.target = "_blank";
        anchor.rel = "noopener noreferrer";
        anchor.textContent = rawUrl;
        container.appendChild(anchor);
      } else {
        container.appendChild(document.createTextNode(rawUrl));
      }
      if (trailing) {
        container.appendChild(document.createTextNode(trailing));
      }
      lastIndex = URL_REGEX.lastIndex;
    }
    if (lastIndex < text.length) {
      container.appendChild(document.createTextNode(text.slice(lastIndex)));
    }
  }

  function renderTexts() {
    els.textsCount.textContent = String(state.texts.length);

    if (state.texts.length === 0) {
      els.textsList.replaceChildren();
      els.textsEmpty.classList.remove("hidden");
      return;
    }

    els.textsEmpty.classList.add("hidden");
    const frag = document.createDocumentFragment();

    state.texts.forEach((item, idx) => {
      const content = item.content || "";
      const isNewItem = !state.seenTextIds.has(item.id);
      state.seenTextIds.add(item.id);
      const card = document.createElement("div");
      card.className = `item-card${isNewItem ? " item-enter" : ""}`;
      if (isNewItem && idx < 6) {
        card.style.animationDelay = `${idx * 24}ms`;
      }

      const body = document.createElement("div");
      body.className = "text-snippet-body";
      renderSafeTextContent(body, content);

      const isLongText = content.length > 420 || content.split("\n").length > 8;
      let expandBtn = null;
      if (isLongText) {
        expandBtn = document.createElement("button");
        expandBtn.type = "button";
        expandBtn.className = "text-btn";
        expandBtn.textContent = `Show all (${content.length} chars)`;
        expandBtn.addEventListener("click", () => {
          const isExpanded = body.classList.toggle("expanded");
          expandBtn.textContent = isExpanded ? "Collapse" : `Show all (${content.length} chars)`;
        });
      }

      const footer = document.createElement("div");
      footer.className = "text-snippet-footer";

      const meta = document.createElement("span");
      meta.className = "muted";
      const timeStr = formatTime(item.createdAtMs);
      meta.textContent = `${item.senderLabel || item.sender || "Shared"}${timeStr ? ` • ${timeStr}` : ""}`;

      const actions = document.createElement("div");
      actions.className = "action-group";

      actions.appendChild(
        makeIconButton(ICONS.copy(), "Copy text", async () => {
          const ok = await copyTextSafe(content);
          showToast(ok ? "Copied to clipboard" : "Copy unavailable", ok ? "success" : "error");
        })
      );

      actions.appendChild(
        makeIconButton(ICONS.download(), "Download .txt", () => {
          const link = document.createElement("a");
          link.href = withTokenParam(`/api/text/${encodeURIComponent(item.id)}/download`);
          link.download = "localshare-text.txt";
          document.body.appendChild(link);
          link.click();
          link.remove();
        })
      );

      actions.appendChild(
        makeIconButton(ICONS.trash(), "Delete text", () => deleteText(item.id), "danger")
      );

      footer.append(meta, actions);
      if (expandBtn) {
        card.append(body, expandBtn, footer);
      } else {
        card.append(body, footer);
      }
      frag.appendChild(card);
    });

    els.textsList.replaceChildren(frag);
  }

  function renderTransfers() {
    const merged = [];
    const seenIds = new Set();

    // Server updates for native large downloads / archives keep local placeholder synced
    const serverById = new Map();
    for (const srv of state.serverTransfers) {
      serverById.set(srv.id, srv);
    }

    const nowMs = Date.now();
    for (const [localId, local] of state.localTransfers.entries()) {
      const srv = serverById.get(localId);
      if (local.trackFromServer) {
        if (srv) {
          local.hasSeenOnServer = true;
          if (srv.status === "COMPLETED") {
            state.localTransfers.delete(localId);
            state.dismissedTransferIds.add(localId);
            continue;
          }
          local.status = srv.status;
          local.bytesTransferred = srv.bytesTransferred || 0;
          local.totalBytes = srv.totalBytes || local.totalBytes;
          local.speedBytesPerSec = srv.speedBytesPerSec || 0;
          local.errorMessage = srv.errorMessage;
        } else if (local.hasSeenOnServer || (nowMs - (local.createdAtMs || 0) > 15000)) {
          state.localTransfers.delete(localId);
          state.dismissedTransferIds.add(localId);
          continue;
        }
      }
      if (local.status === "COMPLETED") {
        state.localTransfers.delete(localId);
        state.dismissedTransferIds.add(localId);
        continue;
      }
      merged.push(local);
      seenIds.add(localId);
    }
    for (const srv of state.serverTransfers) {
      if (srv.status === "COMPLETED") continue;
      if (!seenIds.has(srv.id) && !state.dismissedTransferIds.has(srv.id)) {
        merged.push({
          id: srv.id,
          fileName: srv.fileName,
          direction: srv.direction,
          status: srv.status,
          bytesTransferred: srv.bytesTransferred || 0,
          totalBytes: srv.totalBytes || 0,
          speedBytesPerSec: srv.speedBytesPerSec || 0,
          errorMessage: srv.errorMessage,
          isServerOnly: true,
        });
      }
    }

    if (merged.length === 0) {
      els.transfersCard.classList.add("hidden");
      els.transfersList.replaceChildren();
      return;
    }

    els.transfersCard.classList.remove("hidden");
    const hasFinished = merged.some((t) => t.status !== "IN_PROGRESS" && t.status !== "QUEUED");
    els.clearTransfersBtn.classList.toggle("hidden", !hasFinished);

    const visibleTransfers = merged.slice(0, 12);
    const structureKey = visibleTransfers
      .map((t) => `${t.id}:${t.status === "IN_PROGRESS" || t.status === "QUEUED" ? "ACT" : t.status}`)
      .join("|");

    const formatTransferMeta = (tr) => {
      const total = Number(tr.totalBytes) || 0;
      const done = Number(tr.bytesTransferred) || 0;
      const pct = total > 0 ? Math.min(100, Math.round((done / total) * 100)) : 0;
      const spd = formatSpeed(tr.speedBytesPerSec);
      let text = "";
      if (tr.status === "QUEUED") {
        text = `Queued • ${formatBytes(total)}`;
      } else if (tr.status === "IN_PROGRESS") {
        text = total > 0
          ? `${pct}% • ${formatBytes(done)} / ${formatBytes(total)}${spd ? ` • ${spd}` : ""}`
          : `${formatBytes(done)}${spd ? ` • ${spd}` : ""}`;
      } else if (tr.status === "PENDING_APPROVAL") {
        text = `Awaiting host approval • ${formatBytes(total || done)}`;
      } else if (tr.status === "COMPLETED") {
        text = `Completed • ${formatBytes(done || total)}`;
      } else if (tr.status === "CANCELLED") {
        text = "Cancelled";
      } else {
        text = tr.errorMessage || "Failed";
      }
      let fillClass = "progress-fill";
      let widthPct = pct;
      if (tr.status === "COMPLETED") {
        fillClass += " success";
        widthPct = 100;
      } else if (tr.status === "PENDING_APPROVAL") {
        fillClass += " warning";
        widthPct = 100;
      } else if (tr.status === "FAILED" || tr.status === "CANCELLED") {
        fillClass += " error";
      }
      return { text, fillClass, widthPct };
    };

    if (els.transfersList.dataset.structureKey === structureKey) {
      const cards = els.transfersList.children;
      let canPatchInPlace = cards.length === visibleTransfers.length;
      if (canPatchInPlace) {
        visibleTransfers.forEach((tr, idx) => {
          const card = cards[idx];
          const metaEl = card.querySelector(".file-meta");
          const fillEl = card.querySelector(".progress-fill");
          if (metaEl && fillEl) {
            const { text, fillClass, widthPct } = formatTransferMeta(tr);
            if (metaEl.textContent !== text) metaEl.textContent = text;
            if (fillEl.className !== fillClass) fillEl.className = fillClass;
            fillEl.style.width = `${widthPct}%`;
          }
        });
        return;
      }
    }

    els.transfersList.dataset.structureKey = structureKey;
    const frag = document.createDocumentFragment();
    for (const tr of visibleTransfers) {
      const card = document.createElement("div");
      card.className = "item-card";
      card.dataset.transferId = tr.id;

      const row = document.createElement("div");
      row.className = "file-row";

      const dirBox = document.createElement("div");
      dirBox.className = "file-type-icon";
      dirBox.appendChild(tr.direction === "UPLOAD" ? ICONS.uploadArrow() : ICONS.downloadArrow());

      const info = document.createElement("div");
      info.className = "file-info";

      const name = document.createElement("div");
      name.className = "file-name";
      name.textContent = tr.fileName || "Transfer";

      const { text, fillClass, widthPct } = formatTransferMeta(tr);
      const sub = document.createElement("div");
      sub.className = "file-meta";
      sub.textContent = text;

      info.append(name, sub);

      const actions = document.createElement("div");
      actions.className = "action-group";

      if (tr.status === "IN_PROGRESS" || tr.status === "QUEUED") {
        actions.appendChild(
          makeIconButton(ICONS.close(), "Cancel transfer", () => cancelTransfer(tr), "danger")
        );
      } else if ((tr.status === "FAILED" || tr.status === "CANCELLED") && tr.retryFn) {
        actions.appendChild(
          makeIconButton(ICONS.retry(), "Retry", () => tr.retryFn())
        );
      }

      row.append(dirBox, info, actions);

      const track = document.createElement("div");
      track.className = "progress-track";
      const fill = document.createElement("div");
      fill.className = fillClass;
      fill.style.width = `${widthPct}%`;
      track.appendChild(fill);

      card.append(row, track);
      frag.appendChild(card);
    }

    els.transfersList.replaceChildren(frag);
  }

  function handleSelectedFiles(fileList) {
    const files = Array.from(fileList || []);
    if (files.length === 0) return;

    const maxBytes = Number(state.status.maxUploadBytes) || (512 * 1024 * 1024);
    for (const file of files) {
      if (file.size > maxBytes) {
        showToast(`${file.name} exceeds ${state.status.maxUploadMb} MB limit`, "error");
        continue;
      }
      enqueueUpload(file);
    }
  }

  function enqueueUpload(file, replaceId = null) {
    if (replaceId) {
      state.localTransfers.delete(replaceId);
      state.dismissedTransferIds.add(replaceId);
    }
    const transferId = generateId();
    const record = {
      id: transferId,
      fileName: file.name,
      direction: "UPLOAD",
      status: "QUEUED",
      bytesTransferred: 0,
      totalBytes: file.size,
      speedBytesPerSec: 0,
      errorMessage: null,
      file,
      xhr: null,
      cancelled: false,
      retryFn: () => enqueueUpload(file, transferId),
    };
    state.localTransfers.set(transferId, record);
    state.uploadQueue.push(record);
    renderTransfers();
    pumpUploadQueue();
  }

  function pumpUploadQueue() {
    while (state.activeUploadCount < MAX_CONCURRENT_UPLOADS && state.uploadQueue.length > 0) {
      const next = state.uploadQueue.shift();
      if (!next || next.cancelled) continue;
      runStreamingUpload(next);
    }
  }

  function runStreamingUpload(record) {
    const file = record.file;
    state.activeUploadCount += 1;
    record.status = "IN_PROGRESS";
    record.bytesTransferred = 0;
    record.speedBytesPerSec = 0;
    record.errorMessage = null;
    record.cancelled = false;
    renderTransfers();

    const xhr = new XMLHttpRequest();
    record.xhr = xhr;
    let lastBytes = 0;
    let lastTime = Date.now();

    const finishSlot = () => {
      record.xhr = null;
      record.speedBytesPerSec = 0;
      state.activeUploadCount = Math.max(0, state.activeUploadCount - 1);
      pumpUploadQueue();
    };

    xhr.open("POST", "/api/files/upload", true);
    xhr.withCredentials = true;
    if (state.sessionToken) {
      xhr.setRequestHeader("X-Session-Token", state.sessionToken);
    }
    xhr.setRequestHeader("X-File-Name", encodeURIComponent(file.name));
    xhr.setRequestHeader("X-Transfer-Id", record.id);
    xhr.setRequestHeader("Content-Type", "application/octet-stream");

    xhr.upload.onprogress = (ev) => {
      if (!ev.lengthComputable) return;
      const now = Date.now();
      const dt = (now - lastTime) / 1000;
      if (dt >= 0.25) {
        record.speedBytesPerSec = Math.max(0, Math.round((ev.loaded - lastBytes) / dt));
        lastBytes = ev.loaded;
        lastTime = now;
      }
      record.bytesTransferred = ev.loaded;
      record.totalBytes = ev.total;
      renderTransfers();
    };

    xhr.onload = async () => {
      finishSlot();

      if (xhr.status === 401) {
        record.status = "FAILED";
        record.errorMessage = "Session expired";
        renderTransfers();
        state.sessionToken = null;
        showAuthGate("Session expired");
        return;
      }

      let payload = {};
      try {
        payload = JSON.parse(xhr.responseText || "{}");
      } catch (_) {}

      if (xhr.status === 202 || payload.pendingApproval) {
        record.status = "PENDING_APPROVAL";
        record.bytesTransferred = file.size;
        renderTransfers();
        showToast(`${file.name} waiting for host approval`, "warning");
        return;
      }

      if (xhr.status >= 200 && xhr.status < 300) {
        state.localTransfers.delete(record.id);
        state.dismissedTransferIds.add(record.id);
        renderTransfers();
        showToast(`Uploaded ${file.name}`, "success");
        await fetchAllData();
        return;
      }

      record.status = "FAILED";
      record.errorMessage = payload.error || `Upload failed (${xhr.status})`;
      renderTransfers();
      showToast(record.errorMessage, "error");
    };

    xhr.onerror = () => {
      finishSlot();
      record.status = "FAILED";
      record.errorMessage = "Network error";
      renderTransfers();
      showToast(`Failed to upload ${file.name}`, "error");
    };

    xhr.onabort = () => {
      finishSlot();
      record.status = "CANCELLED";
      renderTransfers();
    };

    xhr.send(file);
  }

  async function startDownload(file, replaceId = null) {
    if (replaceId) {
      state.localTransfers.delete(replaceId);
      state.dismissedTransferIds.add(replaceId);
    }
    const transferId = generateId();
    const baseUrl = `/api/files/${encodeURIComponent(file.id)}/download`;
    const url = withTokenParam(withQueryParam(baseUrl, "transferId", transferId));
    const canStreamToBlob = typeof ReadableStream !== "undefined" &&
      typeof AbortController !== "undefined" &&
      (Number(file.sizeBytes) || 0) <= STREAM_DOWNLOAD_LIMIT_BYTES;

    if (!canStreamToBlob) {
      const record = {
        id: transferId,
        fileName: file.name,
        direction: "DOWNLOAD",
        status: "IN_PROGRESS",
        bytesTransferred: 0,
        totalBytes: Number(file.sizeBytes) || 0,
        speedBytesPerSec: 0,
        errorMessage: null,
        trackFromServer: true,
        createdAtMs: Date.now(),
        retryFn: () => startDownload(file, transferId),
      };
      state.localTransfers.set(transferId, record);
      renderTransfers();
      triggerBrowserDownload(url, file.name);
      return;
    }

    const controller = new AbortController();
    const record = {
      id: transferId,
      fileName: file.name,
      direction: "DOWNLOAD",
      status: "IN_PROGRESS",
      bytesTransferred: 0,
      totalBytes: Number(file.sizeBytes) || 0,
      speedBytesPerSec: 0,
      errorMessage: null,
      abortController: controller,
      retryFn: () => startDownload(file, transferId),
    };
    state.localTransfers.set(transferId, record);
    renderTransfers();

    try {
      const res = await fetch(url, {
        credentials: "same-origin",
        headers: authHeaders({ "X-Transfer-Id": transferId }),
        signal: controller.signal,
      });

      if (res.status === 401) {
        state.sessionToken = null;
        showAuthGate("Session expired");
        throw new Error("Session expired");
      }
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || "Download failed");
      }

      if (!res.body || typeof res.body.getReader !== "function") {
        record.trackFromServer = true;
        record.createdAtMs = Date.now();
        renderTransfers();
        triggerBrowserDownload(url, file.name);
        return;
      }

      const contentLen = Number(res.headers.get("Content-Length")) || record.totalBytes;
      if (contentLen > 0) record.totalBytes = contentLen;

      const reader = res.body.getReader();
      const chunks = [];
      let received = 0;
      let lastBytes = 0;
      let lastTime = Date.now();

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        chunks.push(value);
        received += value.byteLength;
        record.bytesTransferred = received;

        const now = Date.now();
        const dt = (now - lastTime) / 1000;
        if (dt >= 0.25) {
          record.speedBytesPerSec = Math.max(0, Math.round((received - lastBytes) / dt));
          lastBytes = received;
          lastTime = now;
          renderTransfers();
        }
      }

      const blob = new Blob(chunks, { type: file.mimeType || "application/octet-stream" });
      const blobUrl = URL.createObjectURL(blob);
      triggerBrowserDownload(blobUrl, file.name);
      setTimeout(() => URL.revokeObjectURL(blobUrl), 60_000);

      state.localTransfers.delete(record.id);
      state.dismissedTransferIds.add(record.id);
      renderTransfers();
      showToast(`Downloaded ${file.name}`, "success");
    } catch (err) {
      record.speedBytesPerSec = 0;
      if (err && err.name === "AbortError") {
        record.status = "CANCELLED";
      } else {
        record.status = "FAILED";
        record.errorMessage = (err && err.message) || "Download failed";
        showToast(record.errorMessage, "error");
      }
      renderTransfers();
    }
  }

  function startArchiveDownload(fileList, label, replaceId = null) {
    if (!fileList || fileList.length === 0) return;
    if (fileList.length === 1) {
      startDownload(fileList[0], replaceId);
      return;
    }

    if (replaceId) {
      state.localTransfers.delete(replaceId);
      state.dismissedTransferIds.add(replaceId);
    }

    const transferId = generateId();
    const ids = fileList.map((f) => f.id).join(",");
    const totalBytes = fileList.reduce((acc, f) => acc + (Number(f.sizeBytes) || 0), 0);

    let url = withQueryParam("/api/files/archive", "ids", ids);
    url = withQueryParam(url, "transferId", transferId);
    url = withTokenParam(url);

    const record = {
      id: transferId,
      fileName: label || `LocalShare (${fileList.length} files).zip`,
      direction: "DOWNLOAD",
      status: "IN_PROGRESS",
      bytesTransferred: 0,
      totalBytes,
      speedBytesPerSec: 0,
      errorMessage: null,
      trackFromServer: true,
      createdAtMs: Date.now(),
      retryFn: () => startArchiveDownload(fileList, label, transferId),
    };
    state.localTransfers.set(transferId, record);
    renderTransfers();
    triggerBrowserDownload(url, "LocalShare-Files.zip");
    showToast(`Downloading ${fileList.length} files`, "info");
  }

  function triggerBrowserDownload(href, filename) {
    const link = document.createElement("a");
    link.href = href;
    link.download = filename || "download";
    link.rel = "noopener";
    document.body.appendChild(link);
    link.click();
    link.remove();
  }

  async function cancelTransfer(tr) {
    tr.cancelled = true;
    tr.status = "CANCELLED";
    tr.speedBytesPerSec = 0;
    renderTransfers();
    try {
      await Promise.race([
        apiFetch(`/api/transfers/${encodeURIComponent(tr.id)}/cancel`, { method: "POST" }),
        new Promise((resolve) => setTimeout(resolve, 250)),
      ]);
    } catch (_) {}
    if (tr.xhr) {
      tr.xhr.abort();
    }
    if (tr.abortController) {
      tr.abortController.abort();
    }
  }

  async function deleteFile(file) {
    try {
      const res = await apiFetch(`/api/files/${encodeURIComponent(file.id)}`, { method: "DELETE" });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || "Delete failed");
      }
      state.selectedFileIds.delete(file.id);
      state.files = state.files.filter((f) => f.id !== file.id);
      state.lastFilesKey = JSON.stringify(state.files);
      renderFiles();
      showToast(`Removed ${file.name}`);
    } catch (err) {
      showToast(err.message || "Unable to remove file", "error");
    }
  }

  async function deleteAllFiles() {
    if (!window.confirm("Delete all unpinned and unarchived files? Pinned and archived files will be kept.")) {
      return;
    }
    try {
      const res = await apiFetch("/api/files/delete-all", { method: "POST" });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || "Delete failed");
      }
      const data = await res.json().catch(() => ({}));
      const deleted = Number(data.deleted) || 0;
      state.selectedFileIds.clear();
      await fetchAllData();
      showToast(
        deleted > 0
          ? `Deleted ${deleted} file${deleted === 1 ? "" : "s"} (pinned kept)`
          : "No unpinned files to delete",
        deleted > 0 ? "success" : "info"
      );
    } catch (err) {
      showToast(err.message || "Unable to delete files", "error");
    }
  }

  async function sendText(content) {
    if (!content || !content.trim()) {
      showToast("Enter text to share", "warning");
      return;
    }
    if (content.length > MAX_TEXT_LENGTH) {
      showToast(`Text exceeds ${MAX_TEXT_LENGTH} character limit`, "error");
      return;
    }
    els.sendTextBtn.disabled = true;
    try {
      const res = await apiFetch("/api/text", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ content }),
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || "Unable to share text");
      }
      els.textInput.value = "";
      updateCharCount();
      showToast("Text shared", "success");
      await fetchAllData();
    } catch (err) {
      showToast(err.message || "Failed to send text", "error");
    } finally {
      els.sendTextBtn.disabled = false;
    }
  }

  async function deleteText(id) {
    try {
      const res = await apiFetch(`/api/text/${encodeURIComponent(id)}`, { method: "DELETE" });
      if (!res.ok) throw new Error("Unable to delete text");
      state.texts = state.texts.filter((t) => t.id !== id);
      state.lastTextsKey = JSON.stringify(state.texts);
      renderTexts();
    } catch (err) {
      showToast(err.message || "Delete failed", "error");
    }
  }

  function showPreviewFallback(message, file) {
    const wrap = document.createElement("div");
    wrap.className = "empty-state";

    const msg = document.createElement("div");
    msg.className = "error-banner";
    msg.textContent = message;

    const dlBtn = document.createElement("button");
    dlBtn.type = "button";
    dlBtn.className = "btn btn-primary btn-sm";
    dlBtn.textContent = "Download File";
    dlBtn.addEventListener("click", () => startDownload(file));

    wrap.append(msg, dlBtn);
    els.previewBody.replaceChildren(wrap);
  }

  async function openPreview(file) {
    closePreview();
    state.activePreviewFile = file;
    const previewUrl = withTokenParam(`/api/files/${encodeURIComponent(file.id)}/preview`);
    els.previewTitle.textContent = file.name || "Preview";
    els.previewMeta.textContent = `${formatBytes(file.sizeBytes)} • ${getFileTypeLabel(file)}`;
    els.previewOpenLink.href = previewUrl;
    els.previewBody.replaceChildren();
    els.previewModal.classList.remove("hidden");

    if (!file.previewable) {
      showPreviewFallback("Preview is not supported for this format", file);
      return;
    }

    const mime = (file.mimeType || "").toLowerCase();

    if (mime.startsWith("image/")) {
      const img = document.createElement("img");
      img.className = "preview-media-img";
      img.alt = file.name || "Image preview";
      img.onerror = () => showPreviewFallback("Unable to render image preview in this browser", file);
      img.src = previewUrl;
      els.previewBody.appendChild(img);
      return;
    }

    if (mime.startsWith("video/")) {
      const video = document.createElement("video");
      video.className = "preview-media-video";
      video.controls = true;
      video.playsInline = true;
      video.preload = "metadata";
      video.onerror = () => showPreviewFallback("Video format not supported by this browser", file);
      video.src = previewUrl;
      els.previewBody.appendChild(video);
      return;
    }

    if (mime.startsWith("audio/")) {
      const audio = document.createElement("audio");
      audio.className = "preview-media-audio";
      audio.controls = true;
      audio.preload = "metadata";
      audio.onerror = () => showPreviewFallback("Audio format not supported by this browser", file);
      audio.src = previewUrl;
      els.previewBody.appendChild(audio);
      return;
    }

    if (mime === "application/pdf") {
      const frame = document.createElement("iframe");
      frame.className = "preview-frame";
      frame.title = file.name || "PDF preview";
      frame.onerror = () => showPreviewFallback("PDF inline preview unavailable", file);
      frame.src = previewUrl;
      els.previewBody.appendChild(frame);
      return;
    }

    // Text / CSV / JSON / YAML safe rendering via textContent (bounded for large files)
    const loading = document.createElement("div");
    loading.className = "muted";
    loading.textContent = "Loading preview...";
    els.previewBody.appendChild(loading);

    const isTruncated = (Number(file.sizeBytes) || 0) > TEXT_PREVIEW_MAX_BYTES;
    try {
      const fetchOpts = isTruncated
        ? { headers: { Range: `bytes=0-${TEXT_PREVIEW_MAX_BYTES - 1}` } }
        : {};
      const res = await apiFetch(previewUrl, fetchOpts);
      if (!res.ok) throw new Error("Preview unavailable");
      const text = await res.text();
      const pre = document.createElement("pre");
      pre.className = "preview-pre";
      pre.textContent = text;
      if (isTruncated) {
        const notice = document.createElement("div");
        notice.className = "muted";
        notice.textContent = `Showing first ${formatBytes(TEXT_PREVIEW_MAX_BYTES)} of ${formatBytes(file.sizeBytes)} — download for full file`;
        els.previewBody.replaceChildren(notice, pre);
      } else {
        els.previewBody.replaceChildren(pre);
      }
    } catch (err) {
      showPreviewFallback(err.message || "Preview unavailable", file);
    }
  }

  function closePreview() {
    const media = els.previewBody.querySelector("video, audio");
    if (media && typeof media.pause === "function") {
      media.pause();
      media.removeAttribute("src");
    }
    if (state.activePreviewBlobUrl) {
      URL.revokeObjectURL(state.activePreviewBlobUrl);
      state.activePreviewBlobUrl = null;
    }
    state.activePreviewFile = null;
    els.previewBody.replaceChildren();
    els.previewModal.classList.add("hidden");
  }

  function updateCharCount() {
    const len = els.textInput.value.length;
    els.textCharCount.textContent = `${len} / ${MAX_TEXT_LENGTH}`;
    els.textCharCount.className = len > MAX_TEXT_LENGTH
      ? "muted char-error"
      : len > MAX_TEXT_LENGTH * 0.9
        ? "muted char-warn"
        : "muted";
  }

  function startPolling() {
    if (state.pollTimer) clearInterval(state.pollTimer);
    state.pollTimer = setInterval(fetchAllData, 2000);
  }

  async function bootstrap() {
    const params = new URLSearchParams(window.location.search);
    const urlToken = params.get("t");
    if (urlToken) {
      window.history.replaceState({}, document.title, "/");
      try {
        await authenticate(urlToken);
        await fetchAllData();
        startPolling();
        return;
      } catch (err) {
        setStatus(false);
        showAuthGate(err.message);
        return;
      }
    }

    try {
      const res = await fetch("/api/session", { credentials: "same-origin" });
      if (res.ok) {
        const data = await res.json().catch(() => ({}));
        if (data.sessionToken) {
          state.sessionToken = data.sessionToken;
        }
        hideAuthGate();
        await fetchAllData();
        startPolling();
        return;
      }
      if (res.status === 401) {
        setStatus(false);
        showAuthGate();
        return;
      }
      if (res.status === 403) {
        const err = await res.json().catch(() => ({}));
        setStatus(false);
        setGlobalError(err.error || "Access denied by host");
        return;
      }
    } catch (_) {}

    setStatus(false);
    setGlobalError("Unable to reach LocalShare host — tap Refresh once server is active");
    startPolling();
  }

  function bindEvents() {
    els.authForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const token = els.tokenInput.value.trim();
      if (!token) return;
      try {
        await authenticate(token);
        els.tokenInput.value = "";
        await fetchAllData();
        startPolling();
      } catch (err) {
        showAuthGate(err.message);
      }
    });

    els.refreshBtn.addEventListener("click", () => {
      els.refreshBtn.classList.remove("is-spinning");
      void els.refreshBtn.offsetWidth;
      els.refreshBtn.classList.add("is-spinning");
      fetchAllData();
    });

    els.uploadBtn.addEventListener("click", (e) => {
      e.stopPropagation();
      els.fileInput.click();
    });

    els.dropzone.addEventListener("click", () => els.fileInput.click());
    els.dropzone.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        els.fileInput.click();
      }
    });

    els.fileInput.addEventListener("change", () => {
      handleSelectedFiles(els.fileInput.files);
      els.fileInput.value = "";
    });

    ["dragenter", "dragover"].forEach((evtName) => {
      els.dropzone.addEventListener(evtName, (e) => {
        e.preventDefault();
        e.stopPropagation();
        els.dropzone.classList.add("drag-over");
      });
    });

    ["dragleave", "drop"].forEach((evtName) => {
      els.dropzone.addEventListener(evtName, (e) => {
        e.preventDefault();
        e.stopPropagation();
        els.dropzone.classList.remove("drag-over");
      });
    });

    els.dropzone.addEventListener("drop", (e) => {
      const files = e.dataTransfer && e.dataTransfer.files;
      handleSelectedFiles(files);
    });

    els.clearTransfersBtn.addEventListener("click", () => {
      for (const [id, tr] of state.localTransfers.entries()) {
        if (tr.status !== "IN_PROGRESS" && tr.status !== "QUEUED") {
          state.localTransfers.delete(id);
          state.dismissedTransferIds.add(id);
        }
      }
      for (const srv of state.serverTransfers) {
        if (srv.status !== "IN_PROGRESS") {
          state.dismissedTransferIds.add(srv.id);
        }
      }
      renderTransfers();
    });

    els.downloadAllBtn.addEventListener("click", () => {
      const filtered = getFilteredFiles();
      startArchiveDownload(filtered, `LocalShare (${filtered.length} files).zip`);
    });

    els.deleteAllBtn.addEventListener("click", deleteAllFiles);

    els.selectAllBtn.addEventListener("click", () => {
      const filtered = getFilteredFiles();
      const allSelected = filtered.length > 0 && filtered.every((f) => state.selectedFileIds.has(f.id));
      if (allSelected) {
        filtered.forEach((f) => state.selectedFileIds.delete(f.id));
      } else {
        filtered.forEach((f) => state.selectedFileIds.add(f.id));
      }
      renderFiles();
    });

    els.downloadSelectedBtn.addEventListener("click", () => {
      const selected = state.files.filter((f) => state.selectedFileIds.has(f.id));
      startArchiveDownload(selected, `LocalShare (${selected.length} selected).zip`);
    });

    els.clearSelectionBtn.addEventListener("click", () => {
      state.selectedFileIds.clear();
      renderFiles();
    });

    document.querySelectorAll(".chip[data-filter]").forEach((chip) => {
      chip.addEventListener("click", () => {
        state.fileFilter = chip.dataset.filter || "ALL";
        document.querySelectorAll(".chip[data-filter]").forEach((btn) => {
          const active = btn === chip;
          btn.classList.toggle("active", active);
          btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        renderFiles();
      });
    });

    els.fileSearch.addEventListener("input", () => {
      state.searchQuery = els.fileSearch.value;
      els.clearSearchBtn.classList.toggle("hidden", !state.searchQuery);
      renderFiles();
    });

    els.clearSearchBtn.addEventListener("click", () => {
      state.searchQuery = "";
      els.fileSearch.value = "";
      els.clearSearchBtn.classList.add("hidden");
      renderFiles();
    });

    els.textInput.addEventListener("input", updateCharCount);
    els.textInput.addEventListener("keydown", (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key === "Enter") {
        e.preventDefault();
        sendText(els.textInput.value);
      }
    });

    els.textForm.addEventListener("submit", (e) => {
      e.preventDefault();
      sendText(els.textInput.value);
    });

    els.previewCloseBtn.addEventListener("click", closePreview);
    els.previewDownloadBtn.addEventListener("click", () => {
      if (state.activePreviewFile) {
        startDownload(state.activePreviewFile);
      }
    });
    els.previewModal.addEventListener("click", (e) => {
      if (e.target === els.previewModal) {
        closePreview();
      }
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && !els.previewModal.classList.contains("hidden")) {
        closePreview();
      }
    });
  }

  function applyInterfaceMode(mode, statusData = null) {
    const isChat = mode === "CHAT";
    state.status.interfaceMode = isChat ? "CHAT" : "FILE_SHARING";
    if (els.fileSharingRoot) {
      els.fileSharingRoot.classList.toggle("hidden", isChat);
    }
    if (els.chatRoot) {
      els.chatRoot.classList.toggle("hidden", !isChat);
    }
    document.body.classList.toggle("chat-mode-active", isChat);
    if (window.LocalShareChat) {
      if (isChat) {
        window.LocalShareChat.activate({
          statusData: statusData || state.status,
          sessionToken: state.sessionToken,
        });
      } else {
        window.LocalShareChat.deactivate();
      }
    }
  }

  window.LocalShareApp = {
    apiFetch,
    showToast,
    copyTextSafe,
    applyInterfaceMode,
    refreshStatus: fetchAllData,
    getSessionToken: () => state.sessionToken,
    getStatus: () => state.status,
    renderSafeTextContent,
  };

  bindEvents();
  bootstrap();
})();
