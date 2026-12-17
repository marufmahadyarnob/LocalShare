(() => {
  "use strict";

  const SVG_NS = "http://www.w3.org/2000/svg";
  const STORAGE_GUEST_ID = "localshare_guest_id";
  const STORAGE_GUEST_NAME = "localshare_guest_name";
  const STORAGE_GUEST_NAMED = "localshare_guest_named";
  const BACKOFF_MS = [1000, 2000, 4000, 8000];
  const QUICK_REACTIONS = ["❤️", "👍", "😂", "😮", "😢", "🔥", "🎉", "👏"];
  const COMMON_EMOJIS = [
    "😀", "😂", "🥰", "😍", "😎", "🤩", "🤔", "😮",
    "😢", "😭", "😡", "🙏", "👍", "👎", "👏", "🙌",
    "❤️", "💔", "🔥", "✨", "🎉", "💯", "🚀", "☕",
    "🎧", "📸", "🎬", "📁", "🔒", "⏱️", "📍", "✅",
  ];
  const FALLBACK_STICKERS = [
    { id: "stk_wave", emoji: "👋", label: "Hello!" },
    { id: "stk_heart", emoji: "❤️", label: "Love it" },
    { id: "stk_fire", emoji: "🔥", label: "Awesome" },
    { id: "stk_laugh", emoji: "😂", label: "Haha" },
    { id: "stk_thumbs", emoji: "👍", label: "Agreed" },
    { id: "stk_party", emoji: "🎉", label: "Congrats!" },
    { id: "stk_rocket", emoji: "🚀", label: "Let's go!" },
    { id: "stk_coffee", emoji: "☕", label: "Break time" },
    { id: "stk_hundred", emoji: "💯", label: "100%" },
    { id: "stk_sparkles", emoji: "✨", label: "Nice!" },
  ];
  const AUTO_DELETE_PRESETS = [
    [0, "Off"],
    [300, "5 minutes"],
    [3600, "1 hour"],
    [86400, "24 hours"],
    [604800, "7 days"],
  ];
  const AVATAR_PALETTE = [
    ["#3B82F6", "#2563EB"],
    ["#10B981", "#059669"],
    ["#8B5CF6", "#7C3AED"],
    ["#F59E0B", "#D97706"],
    ["#EC4899", "#DB2777"],
    ["#06B6D4", "#0891B2"],
  ];

  const chatState = {
    active: false,
    bootstrapped: false,
    peerId: "",
    guestName: "",
    hostName: "Host",
    wsPort: null,
    ws: null,
    wsState: "offline",
    intentionalClose: false,
    kicked: false,
    reconnectAttempt: 0,
    reconnectTimer: null,
    heartbeatTimer: null,
    typingSendTimer: null,
    isSendingTyping: false,
    typingPeers: new Map(),
    conversations: [],
    activeConvId: null,
    filter: "ALL",
    search: "",
    messagesByConv: new Map(),
    pinnedByConv: new Map(),
    hasMoreByConv: new Map(),
    localUnreadByConv: new Map(),
    lastReadAckedByConv: new Map(),
    stickers: FALLBACK_STICKERS.slice(),
    replyTarget: null,
    editTarget: null,
    selectedIds: new Set(),
    threadSearchOpen: false,
    threadSearchQuery: "",
    threadSearchMatches: [],
    threadSearchCursor: 0,
    highlightMessageId: null,
    pendingUploadFiles: [],
    uploadBusy: false,
    forwardMessageIds: [],
    mediaRecorder: null,
    mediaStream: null,
    recChunks: [],
    recStartedAt: 0,
    recTimer: null,
    recCancelled: false,
    galleryList: [],
    galleryIndex: 0,
    activeViewOnceAtt: null,
    participantsByConv: new Map(),
    myRoleByConv: new Map(),
    mutedByConv: new Map(),
    selectedTopicByConv: new Map(),
    addingTopicConvId: null,
    groupModalConvId: null,
    animatedMsgIds: new Set(),
  };

  const els = {
    chatRoot: document.getElementById("chat-root"),
    myName: document.getElementById("chat-my-name"),
    joinGroupBtn: document.getElementById("chat-join-group-btn"),
    profileBtn: document.getElementById("chat-profile-btn"),
    profileModal: document.getElementById("chat-profile-modal"),
    profileForm: document.getElementById("chat-profile-form"),
    profileInput: document.getElementById("chat-profile-input"),
    profileCancel: document.getElementById("chat-profile-cancel"),
    wsPill: document.getElementById("chat-ws-pill"),
    wsText: document.getElementById("chat-ws-text"),
    globalNotice: document.getElementById("chat-global-notice"),
    searchInput: document.getElementById("chat-search-input"),
    convList: document.getElementById("chat-conv-list"),
    convEmpty: document.getElementById("chat-conv-empty"),
    threadPane: document.querySelector(".chat-thread-pane"),
    threadEmpty: document.getElementById("chat-thread-empty"),
    threadActive: document.getElementById("chat-thread-active"),
    backBtn: document.getElementById("chat-back-btn"),
    peerAvatar: document.getElementById("chat-peer-avatar"),
    peerTitle: document.getElementById("chat-peer-title"),
    peerStatus: document.getElementById("chat-peer-status"),
    threadGroupBtn: document.getElementById("chat-thread-group-btn"),
    threadSearchBtn: document.getElementById("chat-thread-search-btn"),
    autoDeleteBtn: document.getElementById("chat-thread-autodelete-btn"),
    pinBtn: document.getElementById("chat-thread-pin-btn"),
    muteBtn: document.getElementById("chat-thread-mute-btn"),
    archiveBtn: document.getElementById("chat-thread-archive-btn"),
    deleteBtn: document.getElementById("chat-thread-delete-btn"),
    threadSearchBar: document.getElementById("chat-thread-search-bar"),
    threadSearchInput: document.getElementById("chat-thread-search-input"),
    threadSearchCount: document.getElementById("chat-thread-search-count"),
    threadSearchPrev: document.getElementById("chat-thread-search-prev"),
    threadSearchNext: document.getElementById("chat-thread-search-next"),
    threadSearchClose: document.getElementById("chat-thread-search-close"),
    pinnedBar: document.getElementById("chat-pinned-bar"),
    pinnedJumpBtn: document.getElementById("chat-pinned-jump-btn"),
    pinnedText: document.getElementById("chat-pinned-text"),
    pinnedUnpinBtn: document.getElementById("chat-pinned-unpin-btn"),
    selectBar: document.getElementById("chat-select-bar"),
    selectCount: document.getElementById("chat-select-count"),
    selectCopyBtn: document.getElementById("chat-select-copy-btn"),
    selectForwardBtn: document.getElementById("chat-select-forward-btn"),
    selectDeleteBtn: document.getElementById("chat-select-delete-btn"),
    selectCancelBtn: document.getElementById("chat-select-cancel-btn"),
    topicBar: document.getElementById("chat-topic-bar"),
    dropOverlay: document.getElementById("chat-drop-overlay"),
    messagesScroll: document.getElementById("chat-messages-scroll"),
    loadOlderWrap: document.getElementById("chat-load-older-wrap"),
    loadOlderBtn: document.getElementById("chat-load-older-btn"),
    messagesList: document.getElementById("chat-messages-list"),
    scrollLatestBtn: document.getElementById("chat-scroll-latest-btn"),
    mutedBanner: document.getElementById("chat-muted-banner"),
    replyBar: document.getElementById("chat-reply-bar"),
    replyTitle: document.getElementById("chat-reply-title"),
    replyPreview: document.getElementById("chat-reply-preview"),
    replyCancelBtn: document.getElementById("chat-reply-cancel-btn"),
    stickerTray: document.getElementById("chat-sticker-tray"),
    stickerGrid: document.getElementById("chat-sticker-grid"),
    emojiGrid: document.getElementById("chat-emoji-grid"),
    recordingBar: document.getElementById("chat-recording-bar"),
    recTime: document.getElementById("chat-rec-time"),
    recCancelBtn: document.getElementById("chat-rec-cancel-btn"),
    recSendBtn: document.getElementById("chat-rec-send-btn"),
    composerForm: document.getElementById("chat-composer-form"),
    emojiBtn: document.getElementById("chat-emoji-btn"),
    attachBtn: document.getElementById("chat-attach-btn"),
    fileInput: document.getElementById("chat-file-input"),
    composerInput: document.getElementById("chat-composer-input"),
    sendOptsBtn: document.getElementById("chat-send-opts-btn"),
    voiceBtn: document.getElementById("chat-voice-btn"),
    sendBtn: document.getElementById("chat-send-btn"),
    msgMenu: document.getElementById("chat-msg-menu"),
    menuReactions: document.getElementById("chat-menu-reactions"),
    menuActions: document.getElementById("chat-menu-actions"),
    menuClose: document.getElementById("chat-menu-close"),
    uploadModal: document.getElementById("chat-upload-modal"),
    uploadSummary: document.getElementById("chat-upload-summary"),
    uploadCaption: document.getElementById("chat-upload-caption"),
    uploadTopic: document.getElementById("chat-upload-topic"),
    uploadViewOnce: document.getElementById("chat-upload-viewonce"),
    uploadSilent: document.getElementById("chat-upload-silent"),
    uploadProgressWrap: document.getElementById("chat-upload-progress-wrap"),
    uploadProgressBar: document.getElementById("chat-upload-progress-bar"),
    uploadCancel: document.getElementById("chat-upload-cancel"),
    uploadConfirm: document.getElementById("chat-upload-confirm"),
    sendOptsModal: document.getElementById("chat-send-opts-modal"),
    sendOptsTopic: document.getElementById("chat-send-opts-topic"),
    sendOptsList: document.getElementById("chat-send-opts-list"),
    sendOptsClose: document.getElementById("chat-send-opts-close"),
    autoDeleteModal: document.getElementById("chat-autodelete-modal"),
    autoDeleteList: document.getElementById("chat-autodelete-list"),
    autoDeleteClose: document.getElementById("chat-autodelete-close"),
    forwardModal: document.getElementById("chat-forward-modal"),
    forwardList: document.getElementById("chat-forward-list"),
    forwardClose: document.getElementById("chat-forward-close"),
    mediaModal: document.getElementById("chat-media-modal"),
    mediaTitle: document.getElementById("chat-media-title"),
    mediaMeta: document.getElementById("chat-media-meta"),
    mediaPrev: document.getElementById("chat-media-prev"),
    mediaNext: document.getElementById("chat-media-next"),
    mediaZoom: document.getElementById("chat-media-zoom"),
    mediaDownload: document.getElementById("chat-media-download"),
    mediaClose: document.getElementById("chat-media-close"),
    mediaBody: document.getElementById("chat-media-body"),
    joinGroupModal: document.getElementById("chat-join-group-modal"),
    joinGroupForm: document.getElementById("chat-join-group-form"),
    joinCodeInput: document.getElementById("chat-join-code-input"),
    joinGroupCancel: document.getElementById("chat-join-group-cancel"),
    groupModal: document.getElementById("chat-group-modal"),
    groupAvatar: document.getElementById("chat-group-avatar"),
    groupModalTitle: document.getElementById("chat-group-modal-title"),
    groupModalDesc: document.getElementById("chat-group-modal-desc"),
    groupInviteWrap: document.getElementById("chat-group-invite-wrap"),
    groupInviteCode: document.getElementById("chat-group-invite-code"),
    groupCopyCode: document.getElementById("chat-group-copy-code"),
    groupEditForm: document.getElementById("chat-group-edit-form"),
    groupEditEmoji: document.getElementById("chat-group-edit-emoji"),
    groupEditTitle: document.getElementById("chat-group-edit-title"),
    groupEditDesc: document.getElementById("chat-group-edit-desc"),
    groupMembersList: document.getElementById("chat-group-members-list"),
    groupLeaveBtn: document.getElementById("chat-group-leave-btn"),
    groupCloseBtn: document.getElementById("chat-group-close-btn"),
  };

  function appBridge() {
    return window.LocalShareApp;
  }

  function storageGet(key) {
    try { return window.localStorage ? window.localStorage.getItem(key) : null; } catch (_) { return null; }
  }

  function storageSet(key, val) {
    try { if (window.localStorage) window.localStorage.setItem(key, val); } catch (_) {}
  }

  function attUrl(att, forceDownload = false) {
    const base = `/api/chat/attachments/${encodeURIComponent(att.id)}`;
    const qs = new URLSearchParams();
    if (chatState.peerId) qs.set("peerId", chatState.peerId);
    const token = appBridge().getSessionToken();
    if (token) qs.set("token", token);
    if (forceDownload) qs.set("download", "1");
    return `${base}?${qs.toString()}`;
  }

  function formatBytes(bytes) {
    const val = Number(bytes) || 0;
    if (val < 1024) return `${val} B`;
    if (val < 1024 * 1024) return `${(val / 1024).toFixed(1)} KB`;
    return `${(val / (1024 * 1024)).toFixed(1)} MB`;
  }

  function formatDuration(ms) {
    const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${m}:${String(s).padStart(2, "0")}`;
  }

  function createSvg(paths, viewBox = "0 0 24 24") {
    const svg = document.createElementNS(SVG_NS, "svg");
    svg.setAttribute("viewBox", viewBox);
    svg.setAttribute("fill", "none");
    svg.setAttribute("stroke", "currentColor");
    svg.setAttribute("stroke-width", "2.1");
    svg.setAttribute("stroke-linecap", "round");
    svg.setAttribute("stroke-linejoin", "round");
    svg.setAttribute("aria-hidden", "true");
    for (const d of paths) {
      const el = document.createElementNS(SVG_NS, d.tag);
      for (const [k, v] of Object.entries(d.attrs)) el.setAttribute(k, v);
      svg.appendChild(el);
    }
    return svg;
  }

  function statusIcon(status) {
    if (status === "SENDING" || status === "SCHEDULED") {
      return createSvg([
        { tag: "circle", attrs: { cx: "12", cy: "12", r: "9" } },
        { tag: "polyline", attrs: { points: "12 7 12 12 15 14" } },
      ]);
    }
    if (status === "FAILED") {
      return createSvg([
        { tag: "circle", attrs: { cx: "12", cy: "12", r: "9" } },
        { tag: "line", attrs: { x1: "12", y1: "8", x2: "12", y2: "12" } },
        { tag: "line", attrs: { x1: "12", y1: "16", x2: "12.01", y2: "16" } },
      ]);
    }
    if (status === "DELIVERED" || status === "READ") {
      return createSvg([
        { tag: "polyline", attrs: { points: "2 13 6 17 14 8" } },
        { tag: "polyline", attrs: { points: "9 13 13 17 22 7" } },
      ]);
    }
    return createSvg([{ tag: "polyline", attrs: { points: "4 13 9 18 20 6" } }]);
  }

  const CHAT_ICONS = {
    play: () => createSvg([{ tag: "polygon", attrs: { points: "7 4 19 12 7 20 7 4" } }]),
    pause: () => createSvg([
      { tag: "rect", attrs: { x: "6", y: "4", width: "4", height: "16", rx: "1" } },
      { tag: "rect", attrs: { x: "14", y: "4", width: "4", height: "16", rx: "1" } },
    ]),
    film: () => createSvg([
      { tag: "rect", attrs: { x: "2", y: "4", width: "20", height: "16", rx: "2.5" } },
      { tag: "polygon", attrs: { points: "10 9 16 12 10 15 10 9" } },
    ]),
    file: () => createSvg([
      { tag: "path", attrs: { d: "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" } },
      { tag: "polyline", attrs: { points: "14 2 14 8 20 8" } },
    ]),
    eye: () => createSvg([
      { tag: "path", attrs: { d: "M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" } },
      { tag: "circle", attrs: { cx: "12", cy: "12", r: "3" } },
    ]),
    pin: () => createSvg([
      { tag: "path", attrs: { d: "M12 17v5" } },
      { tag: "path", attrs: { d: "M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z" } },
    ]),
    users: () => createSvg([
      { tag: "path", attrs: { d: "M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" } },
      { tag: "circle", attrs: { cx: "9", cy: "7", r: "4" } },
      { tag: "path", attrs: { d: "M23 21v-2a4 4 0 0 0-3-3.87" } },
      { tag: "path", attrs: { d: "M16 3.13a4 4 0 0 1 0 7.75" } },
    ]),
    reply: () => createSvg([
      { tag: "polyline", attrs: { points: "9 14 4 9 9 4" } },
      { tag: "path", attrs: { d: "M20 20v-7a4 4 0 0 0-4-4H4" } },
    ]),
    edit: () => createSvg([
      { tag: "path", attrs: { d: "M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7" } },
      { tag: "path", attrs: { d: "M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z" } },
    ]),
    copy: () => createSvg([
      { tag: "rect", attrs: { x: "9", y: "9", width: "13", height: "13", rx: "2" } },
      { tag: "path", attrs: { d: "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" } },
    ]),
    forward: () => createSvg([
      { tag: "polyline", attrs: { points: "15 14 20 9 15 4" } },
      { tag: "path", attrs: { d: "M4 20v-7a4 4 0 0 1 4-4h12" } },
    ]),
    checkSquare: () => createSvg([
      { tag: "polyline", attrs: { points: "9 11 12 14 22 4" } },
      { tag: "path", attrs: { d: "M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" } },
    ]),
    trash: () => createSvg([
      { tag: "polyline", attrs: { points: "3 6 5 6 21 6" } },
      { tag: "path", attrs: { d: "M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6" } },
      { tag: "path", attrs: { d: "M10 11v6" } },
      { tag: "path", attrs: { d: "M14 11v6" } },
    ]),
    bellOff: () => createSvg([
      { tag: "path", attrs: { d: "M13.73 21a2 2 0 0 1-3.46 0" } },
      { tag: "path", attrs: { d: "M18.63 13A17.89 17.89 0 0 1 18 8" } },
      { tag: "path", attrs: { d: "M6.26 6.26A5.86 5.86 0 0 0 6 8c0 7-3 9-3 9h14" } },
      { tag: "line", attrs: { x1: "1", y1: "1", x2: "23", y2: "23" } },
    ]),
    wifi: () => createSvg([
      { tag: "path", attrs: { d: "M5 12.55a11 11 0 0 1 14.08 0" } },
      { tag: "path", attrs: { d: "M8.53 16.11a6 6 0 0 1 6.95 0" } },
      { tag: "line", attrs: { x1: "12", y1: "20", x2: "12.01", y2: "20" } },
    ]),
    clock: () => createSvg([
      { tag: "circle", attrs: { cx: "12", cy: "12", r: "10" } },
      { tag: "polyline", attrs: { points: "12 6 12 12 16 14" } },
    ]),
    tag: () => createSvg([
      { tag: "path", attrs: { d: "M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z" } },
      { tag: "line", attrs: { x1: "7", y1: "7", x2: "7.01", y2: "7" } },
    ]),
  };

  function initialsFor(name) {
    const parts = String(name || "?").trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) return "?";
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[1][0]).toUpperCase();
  }

  function getConvById(convId) {
    return chatState.conversations.find((c) => c.id === convId) || null;
  }

  function isGroupConv(conv) {
    return Boolean(conv && conv.type === "GROUP");
  }

  function sortConversations() {
    chatState.conversations.sort((a, b) => {
      if (Boolean(a.isPinned) !== Boolean(b.isPinned)) return a.isPinned ? -1 : 1;
      return (b.lastMessageAtMs || 0) - (a.lastMessageAtMs || 0);
    });
  }

  function upsertConversation(conv) {
    if (!conv || !conv.id) return;
    const idx = chatState.conversations.findIndex((c) => c.id === conv.id);
    if (idx >= 0) chatState.conversations[idx] = Object.assign({}, chatState.conversations[idx], conv);
    else chatState.conversations.push(conv);
    sortConversations();
  }

  function applyParticipantCache(convId, participants, myRoleOverride, amMutedOverride) {
    if (Array.isArray(participants)) {
      chatState.participantsByConv.set(convId, participants);
      const me = participants.find((p) => p.peerId === chatState.peerId);
      if (me) {
        chatState.myRoleByConv.set(convId, me.role || "MEMBER");
        chatState.mutedByConv.set(convId, Boolean(me.isMuted));
      }
    }
    if (myRoleOverride) chatState.myRoleByConv.set(convId, myRoleOverride);
    if (typeof amMutedOverride === "boolean") chatState.mutedByConv.set(convId, amMutedOverride);
  }

  function applyAvatarStyle(el, title, colorIndex, avatarEmoji) {
    const pair = AVATAR_PALETTE[Math.abs(Number(colorIndex) || 0) % AVATAR_PALETTE.length];
    el.style.background = `linear-gradient(135deg, ${pair[0]}, ${pair[1]})`;
    el.textContent = avatarEmoji && String(avatarEmoji).trim() ? String(avatarEmoji).trim() : initialsFor(title);
  }

  function formatTime(ms) {
    if (!ms) return "";
    try { return new Date(ms).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }); } catch (_) { return ""; }
  }

  function formatListTime(ms) {
    if (!ms) return "";
    const d = new Date(ms);
    const now = new Date();
    if (d.toDateString() === now.toDateString()) return formatTime(ms);
    const yesterday = new Date(now);
    yesterday.setDate(now.getDate() - 1);
    if (d.toDateString() === yesterday.toDateString()) return "Yesterday";
    try { return d.toLocaleDateString([], { month: "short", day: "numeric" }); } catch (_) { return ""; }
  }

  function formatDateLabel(ms) {
    const d = new Date(ms);
    const now = new Date();
    if (d.toDateString() === now.toDateString()) return "Today";
    const yesterday = new Date(now);
    yesterday.setDate(now.getDate() - 1);
    if (d.toDateString() === yesterday.toDateString()) return "Yesterday";
    try { return d.toLocaleDateString([], { month: "short", day: "numeric", year: "numeric" }); } catch (_) { return ""; }
  }

  // Safe DOM Markdown renderer — NEVER uses innerHTML
  function appendInlineWithHighlight(parent, text, needle) {
    if (!needle) {
      parent.appendChild(document.createTextNode(text));
      return;
    }
    const lower = text.toLowerCase();
    const q = needle.toLowerCase();
    let idx = 0;
    while (idx < text.length) {
      const hit = lower.indexOf(q, idx);
      if (hit < 0) {
        parent.appendChild(document.createTextNode(text.slice(idx)));
        break;
      }
      if (hit > idx) parent.appendChild(document.createTextNode(text.slice(idx, hit)));
      const mark = document.createElement("span");
      mark.className = "chat-search-hit";
      mark.textContent = text.slice(hit, hit + needle.length);
      parent.appendChild(mark);
      idx = hit + needle.length;
    }
  }

  function renderChatMarkdown(container, rawText, highlightQuery) {
    container.replaceChildren();
    const text = String(rawText || "");
    if (!text) return;
    const tokenRe = /```(?:\w+\n)?([\s\S]*?)```|`([^`\n]+)`|\*\*([^*\n]+)\*\*|~~([^~\n]+)~~|(?<!\w)\*([^*\n]+)\*(?!\w)|(?<!\w)_([^_\n]+)_(?!\w)|(https?:\/\/[^\s<>"'`]+)/g;
    let cursor = 0;
    let match;
    while ((match = tokenRe.exec(text)) !== null) {
      if (match.index > cursor) {
        appendInlineWithHighlight(container, text.slice(cursor, match.index), highlightQuery);
      }
      if (match[1] !== undefined) {
        const pre = document.createElement("pre");
        pre.className = "chat-code-block";
        pre.textContent = match[1].replace(/^\n|\n$/g, "");
        container.appendChild(pre);
      } else if (match[2] !== undefined) {
        const code = document.createElement("code");
        code.className = "chat-inline-code";
        code.textContent = match[2];
        container.appendChild(code);
      } else if (match[3] !== undefined) {
        const b = document.createElement("strong");
        appendInlineWithHighlight(b, match[3], highlightQuery);
        container.appendChild(b);
      } else if (match[4] !== undefined) {
        const s = document.createElement("s");
        appendInlineWithHighlight(s, match[4], highlightQuery);
        container.appendChild(s);
      } else if (match[5] !== undefined || match[6] !== undefined) {
        const em = document.createElement("em");
        appendInlineWithHighlight(em, match[5] !== undefined ? match[5] : match[6], highlightQuery);
        container.appendChild(em);
      } else if (match[7] !== undefined) {
        const rawUrl = match[7];
        const cleanUrl = rawUrl.replace(/[.,;:!?)]+$/, "");
        if (/^https?:\/\//i.test(cleanUrl)) {
          const a = document.createElement("a");
          a.className = "chat-link";
          a.href = cleanUrl;
          a.target = "_blank";
          a.rel = "noopener noreferrer";
          a.textContent = cleanUrl;
          container.appendChild(a);
          const trailing = rawUrl.slice(cleanUrl.length);
          if (trailing) appendInlineWithHighlight(container, trailing, highlightQuery);
        } else {
          appendInlineWithHighlight(container, rawUrl, highlightQuery);
        }
      }
      cursor = tokenRe.lastIndex;
    }
    if (cursor < text.length) {
      appendInlineWithHighlight(container, text.slice(cursor), highlightQuery);
    }
  }

  function setWsState(stateName) {
    chatState.wsState = stateName;
    if (!els.wsPill || !els.wsText) return;
    if (stateName === "live") {
      els.wsPill.className = "pill pill-online";
      els.wsText.textContent = "Live";
    } else if (stateName === "connecting" || stateName === "reconnecting") {
      els.wsPill.className = "pill pill-warning";
      els.wsText.textContent = stateName === "connecting" ? "Connecting" : "Reconnecting";
    } else {
      els.wsPill.className = "pill pill-offline";
      els.wsText.textContent = "Offline";
    }
  }

  function setChatNotice(msg) {
    if (!els.globalNotice) return;
    if (!msg) {
      els.globalNotice.classList.add("hidden");
      els.globalNotice.textContent = "";
    } else {
      els.globalNotice.textContent = msg;
      els.globalNotice.classList.remove("hidden");
    }
  }

  function newClientMsgId() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      try { return window.crypto.randomUUID(); } catch (_) {}
    }
    return `c_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 10)}`;
  }

  async function loadStickerCatalog() {
    try {
      const res = await appBridge().apiFetch("/api/chat/stickers");
      if (res.ok) {
        const data = await res.json();
        if (Array.isArray(data.stickers) && data.stickers.length > 0) {
          chatState.stickers = data.stickers;
        }
      }
    } catch (_) {}
    renderStickerAndEmojiTray();
  }

  function renderStickerAndEmojiTray() {
    const sFrag = document.createDocumentFragment();
    for (const stk of chatState.stickers) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chat-sticker-btn";
      const icon = document.createElement("span");
      icon.textContent = stk.emoji;
      const lbl = document.createElement("span");
      lbl.textContent = stk.label;
      btn.append(icon, lbl);
      btn.addEventListener("click", () => {
        sendStickerMessage(stk.id);
        els.stickerTray.classList.add("hidden");
      });
      sFrag.appendChild(btn);
    }
    els.stickerGrid.replaceChildren(sFrag);

    const eFrag = document.createDocumentFragment();
    for (const em of COMMON_EMOJIS) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chat-emoji-btn";
      btn.textContent = em;
      btn.addEventListener("click", () => {
        els.composerInput.value += em;
        autoResizeComposer();
        updateSendButtonState();
        els.composerInput.focus();
      });
      eFrag.appendChild(btn);
    }
    els.emojiGrid.replaceChildren(eFrag);
  }

  async function bootstrapChat(statusData) {
    if (statusData && statusData.wsPort) chatState.wsPort = statusData.wsPort;
    const savedId = storageGet(STORAGE_GUEST_ID) || "";
    const savedName = storageGet(STORAGE_GUEST_NAME) || "";
    const qs = new URLSearchParams();
    if (savedId) qs.set("guestId", savedId);
    if (savedName) qs.set("guestName", savedName);

    try {
      const res = await appBridge().apiFetch(`/api/chat/bootstrap?${qs.toString()}`);
      if (!res.ok) throw new Error("Chat bootstrap failed");
      const data = await res.json();
      chatState.peerId = data.peerId || savedId;
      chatState.guestName = data.guestName || savedName || "Guest";
      chatState.hostName = data.hostName || "Host";
      chatState.wsPort = data.wsPort || chatState.wsPort;
      chatState.conversations = Array.isArray(data.conversations) ? data.conversations : [];

      if (chatState.peerId) storageSet(STORAGE_GUEST_ID, chatState.peerId);
      if (chatState.guestName) {
        storageSet(STORAGE_GUEST_NAME, chatState.guestName);
        els.myName.textContent = chatState.guestName;
      }
      setChatNotice("");
      renderConversationList();
      loadStickerCatalog();

      if (window.innerWidth >= 840 && !chatState.activeConvId && chatState.conversations.length > 0) {
        await openConversation(chatState.conversations[0].id);
      }

      if (storageGet(STORAGE_GUEST_NAMED) !== "1") openProfileModal();
      connectWebSocket();
      chatState.bootstrapped = true;
    } catch (err) {
      setChatNotice(err && err.isForbidden ? err.message : "Unable to connect to LocalShare Chat");
    }
  }

  async function refreshWsEndpointIfNeeded() {
    try {
      const res = await appBridge().apiFetch("/api/chat/health");
      if (!res.ok) return null;
      const health = await res.json();
      if (health.interfaceMode && health.interfaceMode !== "CHAT") {
        appBridge().applyInterfaceMode(health.interfaceMode);
        return null;
      }
      if (health.wsPort) chatState.wsPort = health.wsPort;
      return health;
    } catch (_) { return null; }
  }

  async function connectWebSocket() {
    if (!chatState.active || chatState.kicked) return;
    if (chatState.ws && (chatState.ws.readyState === WebSocket.OPEN || chatState.ws.readyState === WebSocket.CONNECTING)) return;
    clearTimeout(chatState.reconnectTimer);

    if (!chatState.wsPort) {
      const health = await refreshWsEndpointIfNeeded();
      if (!chatState.active || !health || !health.wsPort) {
        scheduleReconnect();
        return;
      }
    }

    const token = appBridge().getSessionToken();
    const proto = window.location.protocol === "https:" ? "wss:" : "ws:";
    const query = token ? `?token=${encodeURIComponent(token)}` : "";
    const wsUrl = `${proto}//${window.location.hostname}:${chatState.wsPort}/ws${query}`;

    chatState.intentionalClose = false;
    setWsState(chatState.reconnectAttempt > 0 ? "reconnecting" : "connecting");

    let socket;
    try { socket = new WebSocket(wsUrl); } catch (_) {
      setWsState("offline");
      scheduleReconnect();
      return;
    }
    chatState.ws = socket;

    socket.addEventListener("open", () => {
      if (chatState.ws !== socket) return;
      chatState.reconnectAttempt = 0;
      setWsState("live");
      setChatNotice("");
      sendWsJson({
        type: "hello",
        guestId: chatState.peerId || storageGet(STORAGE_GUEST_ID) || "",
        guestName: chatState.guestName || storageGet(STORAGE_GUEST_NAME) || "",
      });
      startHeartbeat();
    });

    socket.addEventListener("message", (ev) => {
      if (chatState.ws !== socket) return;
      let msg;
      try { msg = JSON.parse(ev.data); } catch (_) { return; }
      handleWsEvent(msg);
    });

    socket.addEventListener("close", () => {
      if (chatState.ws !== socket) return;
      chatState.ws = null;
      stopHeartbeat();
      if (chatState.intentionalClose || !chatState.active || chatState.kicked) {
        setWsState("offline");
        return;
      }
      setWsState("reconnecting");
      scheduleReconnect();
    });
  }

  function scheduleReconnect() {
    clearTimeout(chatState.reconnectTimer);
    if (!chatState.active || chatState.kicked) return;
    const delayMs = BACKOFF_MS[Math.min(chatState.reconnectAttempt, BACKOFF_MS.length - 1)];
    chatState.reconnectAttempt += 1;
    setWsState("reconnecting");
    chatState.reconnectTimer = setTimeout(async () => {
      await refreshWsEndpointIfNeeded();
      connectWebSocket();
    }, delayMs);
  }

  function startHeartbeat() {
    stopHeartbeat();
    chatState.heartbeatTimer = setInterval(() => sendWsJson({ type: "ping", ts: Date.now() }), 20000);
  }

  function stopHeartbeat() {
    if (chatState.heartbeatTimer) {
      clearInterval(chatState.heartbeatTimer);
      chatState.heartbeatTimer = null;
    }
  }

  function sendWsJson(obj) {
    if (!chatState.ws || chatState.ws.readyState !== WebSocket.OPEN) return false;
    try { chatState.ws.send(JSON.stringify(obj)); return true; } catch (_) { return false; }
  }

  function handleWsEvent(msg) {
    if (!msg || !msg.type) return;

    switch (msg.type) {
      case "welcome": {
        if (msg.peerId) { chatState.peerId = msg.peerId; storageSet(STORAGE_GUEST_ID, msg.peerId); }
        if (msg.guestName) { chatState.guestName = msg.guestName; els.myName.textContent = msg.guestName; }
        if (msg.hostName) chatState.hostName = msg.hostName;
        if (msg.interfaceMode && msg.interfaceMode !== "CHAT") {
          appBridge().applyInterfaceMode(msg.interfaceMode);
          return;
        }
        if (Array.isArray(msg.conversations)) {
          chatState.conversations = msg.conversations;
          renderConversationList();
        }
        if (chatState.activeConvId) loadConversationMessages(chatState.activeConvId, false);
        break;
      }

      case "mode_changed": {
        appBridge().applyInterfaceMode(msg.interfaceMode || "FILE_SHARING");
        break;
      }

      case "message_new": {
        const convId = msg.conversationId;
        const message = msg.message;
        if (!convId || !message) break;
        upsertMessage(convId, message);
        updateConversationPreview(convId, message);
        if (message.senderId !== chatState.peerId && message.messageType !== "SYSTEM") {
          sendWsJson({ type: "ack_delivered", conversationId: convId, messageIds: [message.id] });
          if (chatState.activeConvId === convId && document.visibilityState === "visible") {
            sendReadReceipt(convId, message.createdAtMs);
          } else {
            chatState.localUnreadByConv.set(convId, (chatState.localUnreadByConv.get(convId) || 0) + 1);
          }
        }
        renderConversationList();
        if (chatState.activeConvId === convId) {
          updateTopicBar(convId);
          renderMessages(convId, true);
        }
        break;
      }

      case "message_ack": {
        const clientMsgId = msg.clientMsgId;
        const convId = msg.conversationId || chatState.activeConvId;
        if (!convId || !clientMsgId) break;
        const list = chatState.messagesByConv.get(convId) || [];
        const target = list.find((m) => m.clientMsgId === clientMsgId);
        if (target) {
          if (msg.messageId) target.id = msg.messageId;
          if (msg.status) target.status = msg.status;
          if (msg.createdAtMs) target.createdAtMs = msg.createdAtMs;
          if (msg.expiresAtMs) target.expiresAtMs = msg.expiresAtMs;
          if (msg.status === "FAILED") target.error = msg.error || "Failed";
          if (chatState.activeConvId === convId) renderMessages(convId, false);
          updateConversationPreview(convId, target);
          renderConversationList();
        }
        break;
      }

      case "message_edited":
      case "message_deleted": {
        const convId = msg.conversationId;
        const updated = msg.message;
        if (!convId || !updated) break;
        upsertMessage(convId, updated);
        if (chatState.activeConvId === convId) renderMessages(convId, false);
        refreshPinnedFromMessages(convId);
        break;
      }

      case "message_hidden":
      case "message_expired": {
        const convId = msg.conversationId;
        const msgId = msg.messageId;
        if (!convId || !msgId) break;
        const list = (chatState.messagesByConv.get(convId) || []).filter((m) => m.id !== msgId);
        chatState.messagesByConv.set(convId, list);
        refreshPinnedFromMessages(convId);
        if (chatState.activeConvId === convId) renderMessages(convId, false);
        break;
      }

      case "message_reactions": {
        const convId = msg.conversationId;
        const msgId = msg.messageId;
        const list = chatState.messagesByConv.get(convId) || [];
        const target = list.find((m) => m.id === msgId);
        if (target) {
          target.reactions = Array.isArray(msg.reactions) ? msg.reactions : [];
          if (chatState.activeConvId === convId) renderMessages(convId, false);
        }
        break;
      }

      case "message_pinned": {
        const convId = msg.conversationId;
        if (msg.message) upsertMessage(convId, msg.message);
        refreshPinnedFromMessages(convId);
        if (chatState.activeConvId === convId) renderMessages(convId, false);
        break;
      }

      case "attachment_viewed": {
        const convId = msg.conversationId;
        const msgId = msg.messageId;
        const attId = msg.attachmentId;
        const list = chatState.messagesByConv.get(convId) || [];
        const target = list.find((m) => m.id === msgId);
        if (target && Array.isArray(target.attachments)) {
          const att = target.attachments.find((a) => a.id === attId);
          if (att) att.viewedByPeer = true;
          if (chatState.activeConvId === convId) renderMessages(convId, false);
        }
        break;
      }

      case "conversation_created": {
        const created = msg.conversation;
        if (created && created.id) {
          upsertConversation(created);
          applyParticipantCache(created.id, msg.participants);
          renderConversationList();
        }
        break;
      }

      case "group_participants_updated": {
        const convId = msg.conversationId || (msg.conversation && msg.conversation.id);
        if (msg.conversation && msg.conversation.id) upsertConversation(msg.conversation);
        if (convId) applyParticipantCache(convId, msg.participants);
        renderConversationList();
        if (convId && chatState.activeConvId === convId) {
          updateThreadHeader();
          updateMutedComposerState();
        }
        if (convId && chatState.groupModalConvId === convId && !els.groupModal.classList.contains("hidden")) {
          renderGroupModalContent(convId);
        }
        break;
      }

      case "group_removed": {
        const convId = msg.conversationId;
        if (!convId) break;
        chatState.conversations = chatState.conversations.filter((c) => c.id !== convId);
        chatState.messagesByConv.delete(convId);
        chatState.participantsByConv.delete(convId);
        chatState.myRoleByConv.delete(convId);
        chatState.mutedByConv.delete(convId);
        chatState.selectedTopicByConv.delete(convId);
        if (chatState.groupModalConvId === convId) {
          chatState.groupModalConvId = null;
          els.groupModal.classList.add("hidden");
        }
        if (chatState.activeConvId === convId) {
          closeConversationActivePane();
        } else {
          renderConversationList();
        }
        const notice = msg.left
          ? "You left the group"
          : msg.blocked
            ? "Removed and blocked from group"
            : "Removed from group";
        appBridge().showToast(notice, "info");
        break;
      }

      case "conversation_updated": {
        const updated = msg.conversation;
        if (updated && updated.id) {
          upsertConversation(updated);
          if (chatState.activeConvId === updated.id) updateThreadHeader();
          if (chatState.groupModalConvId === updated.id && !els.groupModal.classList.contains("hidden")) {
            renderGroupModalContent(updated.id);
          }
          renderConversationList();
        }
        break;
      }

      case "message_status": {
        const convId = msg.conversationId;
        const status = msg.status;
        const ids = Array.isArray(msg.messageIds) ? new Set(msg.messageIds) : null;
        if (!convId || !status || !ids) break;
        const list = chatState.messagesByConv.get(convId) || [];
        let changed = false;
        for (const m of list) {
          if (ids.has(m.id) && (status === "READ" || (status === "DELIVERED" && m.status !== "READ"))) {
            m.status = status;
            changed = true;
          }
        }
        if (changed && chatState.activeConvId === convId) renderMessages(convId, false);
        break;
      }

      case "typing": {
        const convId = msg.conversationId;
        if (!convId || msg.peerId === chatState.peerId) break;
        const existingTimer = chatState.typingPeers.get(convId);
        if (existingTimer) clearTimeout(existingTimer);
        if (msg.isTyping) {
          const timer = setTimeout(() => {
            chatState.typingPeers.delete(convId);
            renderConversationList();
            updateThreadHeader();
          }, 4200);
          chatState.typingPeers.set(convId, timer);
        } else {
          chatState.typingPeers.delete(convId);
        }
        renderConversationList();
        if (chatState.activeConvId === convId) updateThreadHeader();
        break;
      }

      case "presence_update": {
        let changed = false;
        for (const c of chatState.conversations) {
          if (msg.peerId === "host" || c.peerId === msg.peerId) {
            c.isOnline = Boolean(msg.isOnline);
            if (msg.lastActiveAtMs) c.lastActiveAtMs = msg.lastActiveAtMs;
            changed = true;
          }
        }
        if (changed) {
          renderConversationList();
          updateThreadHeader();
        }
        break;
      }

      case "profile_updated": {
        if (msg.guestName) {
          chatState.guestName = msg.guestName;
          storageSet(STORAGE_GUEST_NAME, msg.guestName);
          els.myName.textContent = msg.guestName;
        }
        break;
      }

      case "server_stopping": {
        setChatNotice("Host server paused — waiting for Host to resume...");
        setWsState("reconnecting");
        break;
      }

      case "kicked_or_blocked": {
        chatState.kicked = true;
        chatState.intentionalClose = true;
        setWsState("offline");
        setChatNotice(msg.reason || "Session ended by Host");
        break;
      }

      case "error": {
        if (msg.message) appBridge().showToast(msg.message, "error");
        break;
      }
    }
  }

  function upsertMessage(convId, message) {
    const list = chatState.messagesByConv.get(convId) || [];
    const idx = list.findIndex((m) => m.id === message.id || (message.clientMsgId && m.clientMsgId === message.clientMsgId));
    if (idx >= 0) {
      list[idx] = Object.assign({}, list[idx], message);
    } else {
      list.push(message);
    }
    list.sort((a, b) => (a.createdAtMs || 0) - (b.createdAtMs || 0));
    chatState.messagesByConv.set(convId, list);
  }

  function refreshPinnedFromMessages(convId) {
    const list = chatState.messagesByConv.get(convId) || [];
    const pinned = list.filter((m) => m.isPinned && !m.isDeleted);
    chatState.pinnedByConv.set(convId, pinned);
    if (convId === chatState.activeConvId) updatePinnedBar(convId);
  }

  function updatePinnedBar(convId) {
    const pinned = chatState.pinnedByConv.get(convId) || [];
    if (pinned.length === 0) {
      els.pinnedBar.classList.add("hidden");
      return;
    }
    const latest = pinned[pinned.length - 1];
    const att = Array.isArray(latest.attachments) ? latest.attachments[0] : null;
    els.pinnedText.textContent = latest.body || (att ? att.fileName : "Attachment");
    els.pinnedBar.classList.remove("hidden");
  }

  function updateConversationPreview(convId, message) {
    const conv = chatState.conversations.find((c) => c.id === convId);
    if (!conv) return;
    if (message.status === "SCHEDULED") return;
    const att = Array.isArray(message.attachments) ? message.attachments[0] : null;
    conv.lastMessagePreview = message.body
      ? String(message.body).split("\n")[0].slice(0, 90)
      : (att ? `📎 ${att.fileName}` : message.messageType);
    conv.lastMessageAtMs = message.createdAtMs || Date.now();
    chatState.conversations.sort((a, b) => {
      if (Boolean(a.isPinned) !== Boolean(b.isPinned)) return a.isPinned ? -1 : 1;
      return (b.lastMessageAtMs || 0) - (a.lastMessageAtMs || 0);
    });
  }

  async function loadConversationMessages(convId, loadOlder = false) {
    if (!chatState.peerId) return;
    const current = chatState.messagesByConv.get(convId) || [];
    const before = loadOlder && current.length > 0 ? current[0].createdAtMs : null;
    let url = `/api/chat/conversations/${encodeURIComponent(convId)}/messages?peerId=${encodeURIComponent(chatState.peerId)}&limit=50`;
    if (before) url += `&before=${encodeURIComponent(before)}`;

    try {
      const res = await appBridge().apiFetch(url);
      if (!res.ok) return;
      const data = await res.json();
      const fetched = Array.isArray(data.messages) ? data.messages : [];
      chatState.hasMoreByConv.set(convId, Boolean(data.hasMore));
      for (const m of fetched) upsertMessage(convId, m);
      if (Array.isArray(data.pinnedMessages)) {
        chatState.pinnedByConv.set(convId, data.pinnedMessages);
        if (chatState.activeConvId === convId) updatePinnedBar(convId);
      } else {
        refreshPinnedFromMessages(convId);
      }

      const unackedHostIds = fetched
        .filter((m) => m.senderId !== chatState.peerId && m.status === "SENT")
        .map((m) => m.id);
      if (unackedHostIds.length > 0) {
        sendWsJson({ type: "ack_delivered", conversationId: convId, messageIds: unackedHostIds });
      }

      renderTopicBar(convId);
      renderMessages(convId, !loadOlder);
      if (chatState.activeConvId === convId && document.visibilityState === "visible") {
        const list = chatState.messagesByConv.get(convId) || [];
        const newest = list[list.length - 1];
        if (newest) sendReadReceipt(convId, newest.createdAtMs);
      }
    } catch (_) {}
  }

  async function loadGroupParticipants(convId) {
    if (!chatState.peerId || !convId) return null;
    try {
      const res = await appBridge().apiFetch(
        `/api/chat/conversations/${encodeURIComponent(convId)}/participants?peerId=${encodeURIComponent(chatState.peerId)}`,
      );
      if (!res.ok) return null;
      const data = await res.json();
      if (data.conversation) upsertConversation(data.conversation);
      applyParticipantCache(convId, data.participants, data.myRole, data.amMuted);
      if (chatState.activeConvId === convId) {
        updateThreadHeader();
        updateMutedComposerState();
      }
      renderConversationList();
      return data;
    } catch (_) {
      return null;
    }
  }

  function sendReadReceipt(convId, upToCreatedAtMs) {
    if (!convId || !chatState.peerId) return;
    const prev = chatState.lastReadAckedByConv.get(convId) || 0;
    if (upToCreatedAtMs <= prev) return;
    chatState.lastReadAckedByConv.set(convId, upToCreatedAtMs);
    chatState.localUnreadByConv.set(convId, 0);

    const conv = chatState.conversations.find((c) => c.id === convId);
    if (conv) conv.markedUnread = false;

    const sent = sendWsJson({ type: "ack_read", conversationId: convId, upToCreatedAtMs });
    if (!sent) {
      appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(convId)}/read`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ peerId: chatState.peerId, upToCreatedAtMs }),
      }).catch(() => {});
    }
  }

  async function openConversation(convId) {
    chatState.activeConvId = convId;
    chatState.selectedIds.clear();
    chatState.addingTopicConvId = null;
    chatState.animatedMsgIds.clear();
    clearReplyAndEdit();
    chatState.localUnreadByConv.set(convId, 0);
    els.chatRoot.classList.add("chat-show-thread");
    els.threadEmpty.classList.add("hidden");
    els.threadActive.classList.remove("hidden");
    updateThreadHeader();
    updateMutedComposerState();
    updateSelectionBar();
    updatePinnedBar(convId);
    updateTopicBar(convId);
    renderConversationList();
    renderMessages(convId, true);
    const conv = getConvById(convId);
    await loadConversationMessages(convId, false);
    if (isGroupConv(conv)) {
      await loadGroupParticipants(convId);
    }
  }

  function closeConversationActivePane() {
    chatState.activeConvId = null;
    chatState.selectedIds.clear();
    chatState.addingTopicConvId = null;
    els.chatRoot.classList.remove("chat-show-thread");
    els.threadActive.classList.add("hidden");
    els.threadEmpty.classList.remove("hidden");
    renderConversationList();
  }

  function closeConversationMobile() {
    chatState.activeConvId = null;
    chatState.selectedIds.clear();
    chatState.addingTopicConvId = null;
    els.chatRoot.classList.remove("chat-show-thread");
    if (window.innerWidth < 840) {
      els.threadActive.classList.add("hidden");
      els.threadEmpty.classList.remove("hidden");
    }
    renderConversationList();
  }

  function renderConversationList() {
    const needle = chatState.search.trim().toLowerCase();
    const filtered = chatState.conversations.filter((c) => {
      const unreadCount = chatState.localUnreadByConv.get(c.id) || 0;
      const matchesFilter = chatState.filter === "ALL"
        ? !c.isArchived
        : chatState.filter === "UNREAD"
          ? (!c.isArchived && (unreadCount > 0 || c.markedUnread))
          : Boolean(c.isArchived);
      const matchesSearch = !needle ||
        (c.title || "").toLowerCase().includes(needle) ||
        (c.lastMessagePreview || "").toLowerCase().includes(needle);
      return matchesFilter && matchesSearch;
    });

    if (filtered.length === 0) {
      els.convList.replaceChildren();
      els.convEmpty.classList.remove("hidden");
      return;
    }

    els.convEmpty.classList.add("hidden");
    const frag = document.createDocumentFragment();

    for (const conv of filtered) {
      const item = document.createElement("button");
      item.type = "button";
      item.className = `chat-conv-item${conv.id === chatState.activeConvId ? " selected" : ""}`;
      item.addEventListener("click", () => openConversation(conv.id));

      const avatarWrap = document.createElement("div");
      avatarWrap.className = "chat-avatar-wrap";
      const avatar = document.createElement("div");
      avatar.className = "chat-avatar";
      applyAvatarStyle(avatar, conv.title || chatState.hostName, conv.avatarColorIndex || 0, conv.avatarEmoji);
      avatarWrap.appendChild(avatar);
      if (conv.isOnline && !isGroupConv(conv)) {
        const dot = document.createElement("span");
        dot.className = "chat-online-dot";
        avatarWrap.appendChild(dot);
      }

      const body = document.createElement("div");
      body.className = "chat-conv-body";
      const topRow = document.createElement("div");
      topRow.className = "chat-conv-top";
      const titleWrap = document.createElement("span");
      titleWrap.className = "chat-conv-title-wrap";
      if (conv.isPinned) {
        const pinBadge = document.createElement("span");
        pinBadge.className = "chat-conv-badge-icon";
        pinBadge.appendChild(CHAT_ICONS.pin());
        titleWrap.appendChild(pinBadge);
      }
      if (isGroupConv(conv)) {
        const grpBadge = document.createElement("span");
        grpBadge.className = "chat-conv-badge-icon";
        grpBadge.appendChild(CHAT_ICONS.users());
        titleWrap.appendChild(grpBadge);
      }
      const title = document.createElement("span");
      title.className = "chat-conv-title";
      title.textContent = conv.title || chatState.hostName;
      titleWrap.appendChild(title);
      const time = document.createElement("span");
      time.className = "chat-conv-time";
      time.textContent = formatListTime(conv.lastMessageAtMs || conv.lastActiveAtMs);
      topRow.append(titleWrap, time);

      const bottomRow = document.createElement("div");
      bottomRow.className = "chat-conv-bottom";
      const isTyping = chatState.typingPeers.has(conv.id);
      const preview = document.createElement("span");
      preview.className = isTyping ? "chat-conv-preview typing" : "chat-conv-preview";
      preview.textContent = isTyping ? "typing..." : (conv.lastMessagePreview || "Tap to chat");
      bottomRow.appendChild(preview);

      const unread = chatState.localUnreadByConv.get(conv.id) || 0;
      if (unread > 0) {
        const badge = document.createElement("span");
        badge.className = "chat-unread-badge";
        badge.textContent = unread > 99 ? "99+" : String(unread);
        bottomRow.appendChild(badge);
      } else if (conv.markedUnread) {
        const dot = document.createElement("span");
        dot.className = "chat-unread-dot";
        bottomRow.appendChild(dot);
      }

      body.append(topRow, bottomRow);
      item.append(avatarWrap, body);
      frag.appendChild(item);
    }
    els.convList.replaceChildren(frag);
  }

  function updateThreadHeader() {
    const conv = getConvById(chatState.activeConvId);
    if (!conv) return;
    const isGroup = isGroupConv(conv);
    const title = conv.title || chatState.hostName || "Host";
    applyAvatarStyle(els.peerAvatar, title, conv.avatarColorIndex || 0, conv.avatarEmoji);
    els.peerTitle.textContent = title;
    const isTyping = chatState.typingPeers.has(conv.id);
    const adLabel = conv.autoDeleteSeconds > 0
      ? ` • ⏱ ${(AUTO_DELETE_PRESETS.find((p) => p[0] === conv.autoDeleteSeconds) || [0, `${conv.autoDeleteSeconds}s`])[1]}`
      : "";
    if (isTyping) {
      const dots = document.createElement("span");
      dots.className = "chat-typing-dots";
      dots.append(document.createElement("i"), document.createElement("i"), document.createElement("i"));
      els.peerStatus.replaceChildren(document.createTextNode("typing"), dots);
      els.peerStatus.className = "chat-peer-status typing";
    } else if (isGroup) {
      const members = chatState.participantsByConv.get(conv.id);
      if (Array.isArray(members) && members.length > 0) {
        const onlineCount = members.filter((m) => m.isOnline).length;
        els.peerStatus.textContent = `${members.length} members • ${onlineCount} online${adLabel}`;
      } else {
        els.peerStatus.textContent = `Group • Local Wi-Fi${adLabel}`;
      }
      els.peerStatus.className = "chat-peer-status online";
    } else {
      els.peerStatus.textContent = `${conv.isOnline ? "Online • Local Wi-Fi" : "Offline"}${adLabel}`;
      els.peerStatus.className = `chat-peer-status${conv.isOnline ? " online" : ""}`;
    }
    els.threadGroupBtn.classList.toggle("hidden", !isGroup);
    els.pinBtn.classList.toggle("active-toggle", Boolean(conv.isPinned));
    els.muteBtn.classList.toggle("active-toggle", Boolean(conv.isMuted));
    els.archiveBtn.classList.toggle("active-toggle", Boolean(conv.isArchived));
    els.autoDeleteBtn.classList.toggle("active-toggle", Boolean(conv.autoDeleteSeconds > 0));
  }

  function isActiveConvMuted() {
    const conv = getConvById(chatState.activeConvId);
    return isGroupConv(conv) && Boolean(chatState.mutedByConv.get(conv.id));
  }

  function updateMutedComposerState() {
    const muted = isActiveConvMuted();
    els.mutedBanner.classList.toggle("hidden", !muted);
    els.composerInput.disabled = muted;
    els.attachBtn.disabled = muted;
    els.voiceBtn.disabled = muted;
    els.emojiBtn.disabled = muted;
    els.sendOptsBtn.disabled = muted;
    if (muted) {
      els.sendBtn.disabled = true;
      els.stickerTray.classList.add("hidden");
    } else {
      updateSendButtonState();
    }
  }

  function getActiveTopicFilter(convId) {
    return (chatState.selectedTopicByConv.get(convId) || "").trim();
  }

  function updateTopicBar(convId) {
    renderTopicBar(convId);
  }

  function renderTopicBar(convId) {
    const conv = getConvById(convId);
    if (!isGroupConv(conv)) {
      els.topicBar.classList.add("hidden");
      els.topicBar.replaceChildren();
      return;
    }
    const list = chatState.messagesByConv.get(convId) || [];
    const selected = getActiveTopicFilter(convId);
    const topicSet = [];
    const seen = new Set();
    for (const m of list) {
      const t = (m.topicName || "").trim();
      if (t && !seen.has(t.toLowerCase())) {
        seen.add(t.toLowerCase());
        topicSet.push(t);
      }
    }
    if (selected && !seen.has(selected.toLowerCase())) {
      topicSet.push(selected);
    }

    const frag = document.createDocumentFragment();
    const allBtn = document.createElement("button");
    allBtn.type = "button";
    allBtn.className = `chat-topic-chip${!selected ? " active" : ""}`;
    allBtn.textContent = "All Topics";
    allBtn.addEventListener("click", () => {
      chatState.selectedTopicByConv.delete(convId);
      renderTopicBar(convId);
      renderMessages(convId, false);
    });
    frag.appendChild(allBtn);

    for (const topic of topicSet) {
      const chip = document.createElement("button");
      chip.type = "button";
      const isSelected = selected.toLowerCase() === topic.toLowerCase();
      chip.className = `chat-topic-chip${isSelected ? " active" : ""}`;
      chip.textContent = `#${topic}`;
      chip.addEventListener("click", () => {
        if (isSelected) chatState.selectedTopicByConv.delete(convId);
        else chatState.selectedTopicByConv.set(convId, topic);
        renderTopicBar(convId);
        renderMessages(convId, false);
      });
      frag.appendChild(chip);
    }

    if (chatState.addingTopicConvId === convId) {
      const input = document.createElement("input");
      input.type = "text";
      input.maxLength = 32;
      input.placeholder = "Topic name...";
      input.className = "input-field chat-topic-add-input";
      input.addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
          e.preventDefault();
          const clean = input.value.trim().replace(/^#+/, "").slice(0, 32);
          chatState.addingTopicConvId = null;
          if (clean) chatState.selectedTopicByConv.set(convId, clean);
          renderTopicBar(convId);
          renderMessages(convId, false);
        } else if (e.key === "Escape") {
          chatState.addingTopicConvId = null;
          renderTopicBar(convId);
        }
      });
      input.addEventListener("blur", () => {
        const clean = input.value.trim().replace(/^#+/, "").slice(0, 32);
        chatState.addingTopicConvId = null;
        if (clean) chatState.selectedTopicByConv.set(convId, clean);
        renderTopicBar(convId);
        renderMessages(convId, false);
      });
      frag.appendChild(input);
      setTimeout(() => input.focus(), 20);
    } else {
      const addBtn = document.createElement("button");
      addBtn.type = "button";
      addBtn.className = "chat-topic-chip";
      addBtn.textContent = "+ Topic";
      addBtn.addEventListener("click", () => {
        chatState.addingTopicConvId = convId;
        renderTopicBar(convId);
      });
      frag.appendChild(addBtn);
    }

    els.topicBar.replaceChildren(frag);
    els.topicBar.classList.remove("hidden");
  }

  function jumpToMessage(messageId) {
    const el = els.messagesList.querySelector(`[data-msg-id="${CSS.escape(messageId)}"]`);
    if (!el) return;
    el.scrollIntoView({ behavior: "smooth", block: "center" });
    el.classList.add("flash-highlight");
    setTimeout(() => el.classList.remove("flash-highlight"), 1800);
  }

  function buildAudioPlayer(att, durationMs) {
    const wrap = document.createElement("div");
    wrap.className = "chat-audio-player";
    const audio = new Audio(attUrl(att));
    audio.preload = "metadata";

    const playBtn = document.createElement("button");
    playBtn.type = "button";
    playBtn.className = "chat-audio-play";
    playBtn.appendChild(CHAT_ICONS.play());
    playBtn.setAttribute("aria-label", "Play audio");

    const track = document.createElement("div");
    track.className = "chat-audio-track";
    const range = document.createElement("input");
    range.type = "range";
    range.min = "0";
    range.max = "100";
    range.value = "0";
    range.className = "chat-audio-range";
    const timeLbl = document.createElement("span");
    timeLbl.className = "chat-audio-time";
    timeLbl.textContent = formatDuration(durationMs || 0);
    track.append(range, timeLbl);

    const speeds = [1, 1.5, 2];
    let speedIdx = 0;
    const speedBtn = document.createElement("button");
    speedBtn.type = "button";
    speedBtn.className = "chat-speed-btn";
    speedBtn.textContent = "1x";
    speedBtn.addEventListener("click", (e) => {
      e.stopPropagation();
      speedIdx = (speedIdx + 1) % speeds.length;
      const spd = speeds[speedIdx];
      audio.playbackRate = spd;
      speedBtn.textContent = `${spd}x`;
    });

    playBtn.addEventListener("click", (e) => {
      e.stopPropagation();
      if (audio.paused) {
        audio.play().catch(() => {});
      } else {
        audio.pause();
      }
    });

    audio.addEventListener("play", () => { playBtn.replaceChildren(CHAT_ICONS.pause()); });
    audio.addEventListener("pause", () => { playBtn.replaceChildren(CHAT_ICONS.play()); });
    audio.addEventListener("ended", () => {
      playBtn.replaceChildren(CHAT_ICONS.play());
      range.value = "0";
    });
    audio.addEventListener("timeupdate", () => {
      const dur = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : (durationMs / 1000);
      if (dur > 0) range.value = String(Math.min(100, Math.round((audio.currentTime / dur) * 100)));
      timeLbl.textContent = `${formatDuration(audio.currentTime * 1000)} / ${formatDuration(dur * 1000)}`;
    });
    range.addEventListener("input", (e) => {
      e.stopPropagation();
      if (Number.isFinite(audio.duration) && audio.duration > 0) {
        audio.currentTime = (Number(range.value) / 100) * audio.duration;
      }
    });

    wrap.append(playBtn, track, speedBtn);
    return wrap;
  }

  function renderAttachmentContent(msg, att, outgoing) {
    if (att.isViewOnce) {
      const canOpen = !outgoing && !att.viewedByPeer;
      const card = document.createElement("div");
      card.className = `chat-viewonce-card${canOpen ? "" : " expired"}`;
      const lblSpan = document.createElement("span");
      lblSpan.textContent = att.viewedByPeer
        ? "Opened view-once media"
        : outgoing
          ? `View-once ${msg.messageType === "VIDEO" ? "video" : "photo"} sent`
          : "Tap to view once";
      card.replaceChildren(CHAT_ICONS.eye(), lblSpan);
      if (canOpen) {
        card.addEventListener("click", (e) => {
          e.stopPropagation();
          openViewOnceModal(att, msg);
        });
      }
      return card;
    }

    if (msg.messageType === "IMAGE" || msg.messageType === "GIF") {
      const img = document.createElement("img");
      img.className = "chat-media-thumb";
      img.src = attUrl(att);
      img.alt = att.fileName || "Image";
      img.loading = "lazy";
      img.addEventListener("click", (e) => {
        e.stopPropagation();
        openPhotoGallery(msg.conversationId, att.id);
      });
      return img;
    }

    if (msg.messageType === "VIDEO") {
      const card = document.createElement("div");
      card.className = "chat-video-card";
      const iconBadge = document.createElement("span");
      iconBadge.className = "chat-att-badge";
      iconBadge.appendChild(CHAT_ICONS.film());
      const info = document.createElement("div");
      info.className = "chat-doc-info";
      const name = document.createElement("div");
      name.className = "chat-doc-name";
      name.textContent = att.fileName;
      const sub = document.createElement("div");
      sub.className = "muted";
      sub.textContent = `Tap to play video • ${formatBytes(att.sizeBytes)}`;
      info.append(name, sub);
      card.append(iconBadge, info);
      card.addEventListener("click", (e) => {
        e.stopPropagation();
        openVideoModal(att);
      });
      return card;
    }

    if (msg.messageType === "VOICE" || msg.messageType === "AUDIO") {
      return buildAudioPlayer(att, att.durationMs);
    }

    const card = document.createElement("div");
    card.className = "chat-doc-card";
    const left = document.createElement("div");
    left.className = "chat-doc-left";
    const docBadge = document.createElement("span");
    docBadge.className = "chat-att-badge";
    docBadge.appendChild(CHAT_ICONS.file());
    const info = document.createElement("div");
    info.className = "chat-doc-info";
    const name = document.createElement("div");
    name.className = "chat-doc-name";
    name.textContent = att.fileName;
    const meta = document.createElement("div");
    meta.className = "muted";
    meta.textContent = formatBytes(att.sizeBytes);
    info.append(name, meta);
    left.append(docBadge, info);

    const dl = document.createElement("a");
    dl.className = "btn btn-secondary btn-sm";
    dl.href = attUrl(att, true);
    dl.download = att.fileName;
    dl.textContent = "Save";
    dl.addEventListener("click", (e) => e.stopPropagation());
    card.append(left, dl);
    return card;
  }

  function renderMessages(convId, scrollToBottom) {
    const conv = getConvById(convId);
    const isGroup = isGroupConv(conv);
    const activeTopic = isGroup ? getActiveTopicFilter(convId) : "";
    const rawList = chatState.messagesByConv.get(convId) || [];
    const list = activeTopic
      ? rawList.filter((m) => (m.topicName || "").toLowerCase() === activeTopic.toLowerCase())
      : rawList;
    const hasMore = Boolean(chatState.hasMoreByConv.get(convId));
    els.loadOlderWrap.classList.toggle("hidden", !hasMore || rawList.length === 0);

    const frag = document.createDocumentFragment();
    let prevDay = "";
    const selectionMode = chatState.selectedIds.size > 0;
    const highlightNeedle = chatState.threadSearchOpen ? chatState.threadSearchQuery.trim() : "";

    list.forEach((msg, index) => {
      const dayKey = new Date(msg.createdAtMs || Date.now()).toDateString();
      if (dayKey !== prevDay) {
        prevDay = dayKey;
        const sep = document.createElement("div");
        sep.className = "chat-date-sep";
        const chip = document.createElement("span");
        chip.textContent = formatDateLabel(msg.createdAtMs || Date.now());
        sep.appendChild(chip);
        frag.appendChild(sep);
      }

      if (msg.messageType === "SYSTEM") {
        const sys = document.createElement("div");
        sys.dataset.msgId = msg.id;
        sys.className = "chat-system-msg";
        const pill = document.createElement("span");
        pill.textContent = msg.body || "";
        sys.appendChild(pill);
        frag.appendChild(sys);
        return;
      }

      const msgKey = msg.clientMsgId || msg.id;
      const isNewMsg = Boolean(msgKey && !chatState.animatedMsgIds.has(msgKey));
      if (msgKey) chatState.animatedMsgIds.add(msgKey);
      const shouldAnimateEnter = isNewMsg && index >= Math.max(0, list.length - 12);

      const outgoing = msg.senderId === chatState.peerId || (!isGroup && msg.senderRole === "GUEST");
      const next = list[index + 1];
      const sameNext = next && next.messageType !== "SYSTEM" && next.senderId === msg.senderId;

      const row = document.createElement("div");
      row.dataset.msgId = msg.id;
      row.className = `chat-bubble-row ${outgoing ? "outgoing" : "incoming"}${sameNext ? " grouped" : ""}`;

      if (selectionMode) {
        const chk = document.createElement("input");
        chk.type = "checkbox";
        chk.className = "chat-bubble-check";
        chk.checked = chatState.selectedIds.has(msg.id);
        chk.addEventListener("change", () => toggleSelectMessage(msg.id));
        row.appendChild(chk);
      }

      const wrap = document.createElement("div");
      wrap.className = "chat-bubble-wrap";

      if (msg.messageType === "STICKER" && !msg.isDeleted) {
        const stk = chatState.stickers.find((s) => s.id === msg.body);
        const card = document.createElement("div");
        card.className = `chat-sticker-bubble${shouldAnimateEnter ? " chat-bubble-enter" : ""}`;
        if (isGroup && !outgoing) {
          const sName = document.createElement("div");
          sName.className = "chat-sender-name";
          sName.textContent = msg.senderName || "Member";
          card.appendChild(sName);
        }
        const em = document.createElement("div");
        em.className = "chat-sticker-emoji";
        em.textContent = stk ? stk.emoji : msg.body;
        const lbl = document.createElement("div");
        lbl.className = "chat-sticker-label";
        lbl.textContent = stk ? stk.label : "";
        card.append(em, lbl);
        card.addEventListener("click", () => {
          if (selectionMode) toggleSelectMessage(msg.id);
          else openMessageMenu(msg);
        });
        wrap.appendChild(card);
      } else {
        const bubble = document.createElement("div");
        bubble.className = `chat-bubble ${outgoing ? "outgoing" : "incoming"}${shouldAnimateEnter ? " chat-bubble-enter" : ""}`;

        if (isGroup && !outgoing && !msg.isDeleted) {
          const senderTag = document.createElement("div");
          senderTag.className = "chat-sender-name";
          senderTag.textContent = msg.senderName || "Member";
          bubble.appendChild(senderTag);
        }

        if (!msg.isDeleted && msg.topicName) {
          const topicPill = document.createElement("button");
          topicPill.type = "button";
          topicPill.className = "chat-topic-pill";
          topicPill.textContent = `#${msg.topicName}`;
          topicPill.addEventListener("click", (e) => {
            e.stopPropagation();
            const cur = getActiveTopicFilter(convId);
            if (cur.toLowerCase() === msg.topicName.toLowerCase()) {
              chatState.selectedTopicByConv.delete(convId);
            } else {
              chatState.selectedTopicByConv.set(convId, msg.topicName);
            }
            renderTopicBar(convId);
            renderMessages(convId, false);
          });
          bubble.appendChild(topicPill);
        }

        if (!msg.isDeleted && msg.forwardedFromName) {
          const fwd = document.createElement("div");
          fwd.className = "chat-forwarded-tag";
          fwd.textContent = `↪ Forwarded from ${msg.forwardedFromName}`;
          bubble.appendChild(fwd);
        }

        if (!msg.isDeleted && msg.replyToMessageId) {
          const quote = document.createElement("div");
          quote.className = "chat-quote-box";
          const qs = document.createElement("div");
          qs.className = "chat-quote-sender";
          qs.textContent = msg.replySenderName || "Message";
          const qt = document.createElement("div");
          qt.className = "chat-quote-text";
          qt.textContent = msg.replyPreviewText || "Original message";
          quote.append(qs, qt);
          quote.addEventListener("click", (e) => {
            e.stopPropagation();
            jumpToMessage(msg.replyToMessageId);
          });
          bubble.appendChild(quote);
        }

        if (msg.isDeleted) {
          const del = document.createElement("div");
          del.className = "chat-bubble-deleted";
          del.textContent = "This message was deleted";
          bubble.appendChild(del);
        } else {
          const att = Array.isArray(msg.attachments) ? msg.attachments[0] : null;
          if (att) bubble.appendChild(renderAttachmentContent(msg, att, outgoing));

          if (msg.body) {
            const textEl = document.createElement("div");
            textEl.className = "chat-bubble-body";
            renderChatMarkdown(textEl, msg.body, highlightNeedle);
            bubble.appendChild(textEl);
          }
        }

        const meta = document.createElement("div");
        meta.className = "chat-bubble-meta";
        const tags = [];
        if (msg.isPinned) tags.push("📌");
        if (msg.isSilent) tags.push("🔕");
        if (msg.expiresAtMs) tags.push("⏱");
        if (msg.isEdited && !msg.isDeleted) tags.push("edited");
        if (msg.status === "SCHEDULED") tags.push(msg.sendWhenOnline ? "when online" : "scheduled");
        if (tags.length > 0) {
          const tagEl = document.createElement("span");
          tagEl.textContent = tags.join(" ");
          meta.appendChild(tagEl);
        }

        const timeEl = document.createElement("span");
        timeEl.textContent = formatTime(msg.createdAtMs);
        meta.appendChild(timeEl);

        if (outgoing) {
          const tick = document.createElement("span");
          tick.className = `chat-tick ${String(msg.status || "SENT").toLowerCase()}`;
          tick.appendChild(statusIcon(msg.status));
          meta.appendChild(tick);
        }

        bubble.appendChild(meta);
        bubble.addEventListener("click", () => {
          if (selectionMode) toggleSelectMessage(msg.id);
          else openMessageMenu(msg);
        });
        wrap.appendChild(bubble);
      }

      if (!msg.isDeleted && Array.isArray(msg.reactions) && msg.reactions.length > 0) {
        const rxMap = new Map();
        for (const r of msg.reactions) {
          const entry = rxMap.get(r.emoji) || { count: 0, mine: false };
          entry.count += 1;
          if (r.actorId === chatState.peerId) entry.mine = true;
          rxMap.set(r.emoji, entry);
        }
        const rxRow = document.createElement("div");
        rxRow.className = "chat-reactions-row";
        for (const [emoji, info] of rxMap.entries()) {
          const chip = document.createElement("button");
          chip.type = "button";
          chip.className = `chat-reaction-chip${info.mine ? " mine" : ""}`;
          chip.textContent = info.count > 1 ? `${emoji} ${info.count}` : emoji;
          chip.addEventListener("click", (e) => {
            e.stopPropagation();
            toggleReaction(msg.id, emoji);
          });
          rxRow.appendChild(chip);
        }
        wrap.appendChild(rxRow);
      }

      row.appendChild(wrap);
      frag.appendChild(row);
    });

    const wasNearBottom =
      els.messagesScroll.scrollHeight - els.messagesScroll.scrollTop - els.messagesScroll.clientHeight < 90;

    els.messagesList.replaceChildren(frag);

    if (scrollToBottom || wasNearBottom) {
      requestAnimationFrame(() => {
        els.messagesScroll.scrollTop = els.messagesScroll.scrollHeight;
        els.scrollLatestBtn.classList.add("hidden");
      });
    }
  }

  function openMessageMenu(msg) {
    if (msg.messageType === "SYSTEM") return;
    const conv = getConvById(msg.conversationId);
    const outgoing = msg.senderId === chatState.peerId || (!isGroupConv(conv) && msg.senderRole === "GUEST");
    const canEdit = outgoing && !msg.isDeleted && msg.messageType === "TEXT" && (!msg.attachments || msg.attachments.length === 0);

    const rxFrag = document.createDocumentFragment();
    if (!msg.isDeleted) {
      for (const emoji of QUICK_REACTIONS) {
        const btn = document.createElement("button");
        btn.type = "button";
        const active = Array.isArray(msg.reactions) && msg.reactions.some((r) => r.actorId === chatState.peerId && r.emoji === emoji);
        btn.className = `chat-react-pick${active ? " active" : ""}`;
        btn.textContent = emoji;
        btn.addEventListener("click", () => {
          closeMessageMenu();
          toggleReaction(msg.id, emoji);
        });
        rxFrag.appendChild(btn);
      }
    }
    els.menuReactions.replaceChildren(rxFrag);

    const actFrag = document.createDocumentFragment();
    function addAction(iconFn, label, onClick, isDanger = false) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `chat-menu-item${isDanger ? " danger" : ""}`;
      if (typeof iconFn === "function") btn.appendChild(iconFn());
      const span = document.createElement("span");
      span.textContent = label;
      btn.appendChild(span);
      btn.addEventListener("click", () => {
        closeMessageMenu();
        onClick();
      });
      actFrag.appendChild(btn);
    }

    if (!msg.isDeleted) {
      addAction(CHAT_ICONS.reply, "Reply", () => startReply(msg));
      if (canEdit) addAction(CHAT_ICONS.edit, "Edit", () => startEdit(msg));
      if (msg.body && msg.messageType !== "STICKER") {
        addAction(CHAT_ICONS.copy, "Copy text", async () => {
          const ok = await appBridge().copyTextSafe(msg.body);
          appBridge().showToast(ok ? "Copied" : "Copy unavailable", ok ? "success" : "error");
        });
      }
      addAction(CHAT_ICONS.pin, msg.isPinned ? "Unpin message" : "Pin message", () => togglePinMessage(msg.id, !msg.isPinned));
      addAction(CHAT_ICONS.forward, "Forward", () => openForwardModal([msg.id]));
      addAction(CHAT_ICONS.checkSquare, "Select messages", () => toggleSelectMessage(msg.id));
    }
    addAction(CHAT_ICONS.trash, "Delete for me", () => deleteMessage(msg.id, "self"), true);
    if (outgoing && !msg.isDeleted) {
      addAction(CHAT_ICONS.trash, "Delete for everyone", () => deleteMessage(msg.id, "everyone"), true);
    }
    els.menuActions.replaceChildren(actFrag);
    els.msgMenu.classList.remove("hidden");
  }

  function closeMessageMenu() {
    els.msgMenu.classList.add("hidden");
  }

  function startReply(msg) {
    chatState.editTarget = null;
    chatState.replyTarget = msg;
    const att = Array.isArray(msg.attachments) ? msg.attachments[0] : null;
    els.replyTitle.textContent = `Replying to ${msg.senderName || "Message"}`;
    els.replyPreview.textContent = msg.body || (att ? att.fileName : msg.messageType);
    els.replyBar.classList.remove("hidden");
    els.composerInput.focus();
  }

  function startEdit(msg) {
    chatState.replyTarget = null;
    chatState.editTarget = msg;
    els.replyTitle.textContent = "Editing message";
    els.replyPreview.textContent = msg.body || "";
    els.replyBar.classList.remove("hidden");
    els.composerInput.value = msg.body || "";
    autoResizeComposer();
    updateSendButtonState();
    els.composerInput.focus();
  }

  function clearReplyAndEdit() {
    if (chatState.editTarget) {
      els.composerInput.value = "";
      autoResizeComposer();
      updateSendButtonState();
    }
    chatState.replyTarget = null;
    chatState.editTarget = null;
    els.replyBar.classList.add("hidden");
  }

  function toggleSelectMessage(msgId) {
    if (chatState.selectedIds.has(msgId)) chatState.selectedIds.delete(msgId);
    else chatState.selectedIds.add(msgId);
    updateSelectionBar();
    if (chatState.activeConvId) renderMessages(chatState.activeConvId, false);
  }

  function updateSelectionBar() {
    const count = chatState.selectedIds.size;
    els.selectBar.classList.toggle("hidden", count === 0);
    els.selectCount.textContent = `${count} selected`;
  }

  function sendTextMessage(opts = {}) {
    const convId = chatState.activeConvId;
    if (!convId) return;
    if (isActiveConvMuted()) {
      appBridge().showToast("You are muted in this group", "warning");
      return;
    }
    const raw = els.composerInput.value.trim();
    if (!raw) return;

    if (chatState.editTarget) {
      const targetId = chatState.editTarget.id;
      clearReplyAndEdit();
      editMessage(targetId, raw);
      return;
    }

    const replyId = chatState.replyTarget ? chatState.replyTarget.id : null;
    const isSilent = Boolean(opts.isSilent);
    const scheduledForMs = opts.scheduledForMs || 0;
    const sendWhenOnline = Boolean(opts.sendWhenOnline);
    const isScheduled = scheduledForMs > Date.now() || sendWhenOnline;
    const conv = getConvById(convId);
    const topicName = isGroupConv(conv)
      ? ((opts.topicName !== undefined ? opts.topicName : getActiveTopicFilter(convId)) || "").trim().replace(/^#+/, "").slice(0, 32)
      : "";

    const clientMsgId = newClientMsgId();
    const optimistic = {
      id: clientMsgId,
      clientMsgId,
      conversationId: convId,
      senderId: chatState.peerId,
      senderName: chatState.guestName,
      senderRole: "GUEST",
      messageType: "TEXT",
      body: raw,
      status: isScheduled ? "SCHEDULED" : "SENDING",
      replyToMessageId: replyId,
      replySenderName: chatState.replyTarget ? chatState.replyTarget.senderName : null,
      replyPreviewText: chatState.replyTarget ? chatState.replyTarget.body : null,
      topicName,
      isSilent,
      scheduledForMs,
      sendWhenOnline,
      createdAtMs: Date.now(),
    };

    upsertMessage(convId, optimistic);
    updateConversationPreview(convId, optimistic);
    renderConversationList();
    updateTopicBar(convId);
    renderMessages(convId, true);

    clearReplyAndEdit();
    els.composerInput.value = "";
    autoResizeComposer();
    updateSendButtonState();
    emitTyping(false);
    if (!els.composerInput.disabled && document.activeElement !== els.composerInput) {
      try { els.composerInput.focus({ preventScroll: true }); } catch (_) { els.composerInput.focus(); }
    }

    const frame = {
      type: "send_message",
      conversationId: convId,
      clientMsgId,
      body: raw,
      messageType: "TEXT",
      replyToMessageId: replyId || "",
      isSilent,
      scheduledForMs,
      sendWhenOnline,
    };
    if (topicName) frame.topicName = topicName;

    const ok = sendWsJson(frame);
    if (!ok) {
      optimistic.status = "FAILED";
      renderMessages(convId, false);
      appBridge().showToast("Reconnecting — tap Send when Live", "warning");
      connectWebSocket();
    } else if (scheduledForMs > Date.now()) {
      appBridge().showToast("Message scheduled", "success");
    }
  }

  function sendStickerMessage(stickerId) {
    const convId = chatState.activeConvId;
    if (!convId || !stickerId) return;
    if (isActiveConvMuted()) {
      appBridge().showToast("You are muted in this group", "warning");
      return;
    }
    const clientMsgId = newClientMsgId();
    const replyId = chatState.replyTarget ? chatState.replyTarget.id : null;
    const conv = getConvById(convId);
    const topicName = isGroupConv(conv) ? getActiveTopicFilter(convId) : "";
    clearReplyAndEdit();
    const frame = {
      type: "send_message",
      conversationId: convId,
      clientMsgId,
      body: stickerId,
      messageType: "STICKER",
      replyToMessageId: replyId || "",
    };
    if (topicName) frame.topicName = topicName;
    sendWsJson(frame);
  }

  async function editMessage(messageId, newBody) {
    if (sendWsJson({ type: "edit_message", messageId, body: newBody })) return;
    await appBridge().apiFetch(`/api/chat/messages/${encodeURIComponent(messageId)}/edit`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ peerId: chatState.peerId, body: newBody }),
    }).catch(() => {});
  }

  async function deleteMessage(messageId, mode) {
    if (sendWsJson({ type: "delete_message", messageId, mode })) return;
    await appBridge().apiFetch(`/api/chat/messages/${encodeURIComponent(messageId)}/delete`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ peerId: chatState.peerId, mode }),
    }).catch(() => {});
  }

  async function toggleReaction(messageId, emoji) {
    if (sendWsJson({ type: "toggle_reaction", messageId, emoji })) return;
    await appBridge().apiFetch(`/api/chat/messages/${encodeURIComponent(messageId)}/react`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ peerId: chatState.peerId, actorName: chatState.guestName, emoji }),
    }).catch(() => {});
  }

  async function togglePinMessage(messageId, isPinned) {
    if (sendWsJson({ type: "pin_message", messageId, isPinned })) return;
    await appBridge().apiFetch(`/api/chat/messages/${encodeURIComponent(messageId)}/pin`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ peerId: chatState.peerId, isPinned }),
    }).catch(() => {});
  }

  function openUploadModal(filesList) {
    const files = Array.from(filesList || []).filter((f) => f && f.size > 0);
    if (files.length === 0 || !chatState.activeConvId) return;
    if (isActiveConvMuted()) {
      appBridge().showToast("You are muted in this group", "warning");
      return;
    }
    const conv = getConvById(chatState.activeConvId);
    const isGroup = isGroupConv(conv);
    chatState.pendingUploadFiles = files;
    const total = files.reduce((sum, f) => sum + f.size, 0);
    els.uploadSummary.textContent = files.length === 1
      ? `${files[0].name} (${formatBytes(files[0].size)})`
      : `${files.length} files (${formatBytes(total)})`;
    els.uploadCaption.value = "";
    els.uploadTopic.classList.toggle("hidden", !isGroup);
    els.uploadTopic.value = isGroup ? getActiveTopicFilter(conv.id) : "";
    els.uploadViewOnce.checked = false;
    els.uploadSilent.checked = false;
    els.uploadProgressWrap.classList.add("hidden");
    els.uploadProgressBar.style.width = "0%";
    els.uploadConfirm.disabled = false;
    els.uploadModal.classList.remove("hidden");
  }

  function uploadSingleChatFile(convId, file, opts) {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open("POST", `/api/chat/conversations/${encodeURIComponent(convId)}/upload`);
      const token = appBridge().getSessionToken();
      if (token) xhr.setRequestHeader("X-Session-Token", token);
      xhr.setRequestHeader("X-Peer-Id", chatState.peerId);
      xhr.setRequestHeader("X-Sender-Name", encodeURIComponent(chatState.guestName || "Guest"));
      xhr.setRequestHeader("X-File-Name", encodeURIComponent(file.name || "attachment"));
      if (file.type) xhr.setRequestHeader("X-Mime-Type", file.type);
      xhr.setRequestHeader("X-Client-Msg-Id", newClientMsgId());
      if (opts.caption) xhr.setRequestHeader("X-Caption", encodeURIComponent(opts.caption));
      if (opts.topicName) xhr.setRequestHeader("X-Topic-Name", encodeURIComponent(opts.topicName));
      if (opts.replyToId) xhr.setRequestHeader("X-Reply-To-Id", opts.replyToId);
      if (opts.durationMs) xhr.setRequestHeader("X-Duration-Ms", String(opts.durationMs));
      if (opts.isViewOnce) xhr.setRequestHeader("X-View-Once", "true");
      if (opts.isSilent) xhr.setRequestHeader("X-Silent", "true");
      if (opts.messageType) xhr.setRequestHeader("X-Message-Type", opts.messageType);

      xhr.upload.addEventListener("progress", (ev) => {
        if (ev.lengthComputable && typeof opts.onProgress === "function") {
          opts.onProgress(Math.round((ev.loaded / ev.total) * 100));
        }
      });
      xhr.addEventListener("load", () => {
        if (xhr.status >= 200 && xhr.status < 300) {
          try {
            const data = JSON.parse(xhr.responseText);
            if (data.message) {
              upsertMessage(convId, data.message);
              updateConversationPreview(convId, data.message);
              renderConversationList();
              updateTopicBar(convId);
              renderMessages(convId, true);
            }
          } catch (_) {}
          resolve();
        } else {
          let errMsg = "Upload failed";
          try { errMsg = JSON.parse(xhr.responseText).error || errMsg; } catch (_) {}
          reject(new Error(errMsg));
        }
      });
      xhr.addEventListener("error", () => reject(new Error("Network error")));
      xhr.send(file);
    });
  }

  async function confirmUploadModal() {
    if (chatState.uploadBusy || !chatState.activeConvId) return;
    const files = chatState.pendingUploadFiles.slice();
    if (files.length === 0) return;
    chatState.uploadBusy = true;
    els.uploadConfirm.disabled = true;
    els.uploadProgressWrap.classList.remove("hidden");

    const convId = chatState.activeConvId;
    const conv = getConvById(convId);
    const caption = els.uploadCaption.value.trim();
    const topicName = isGroupConv(conv)
      ? els.uploadTopic.value.trim().replace(/^#+/, "").slice(0, 32)
      : "";
    const isViewOnce = els.uploadViewOnce.checked;
    const isSilent = els.uploadSilent.checked;
    const replyToId = chatState.replyTarget ? chatState.replyTarget.id : null;

    try {
      for (let i = 0; i < files.length; i++) {
        await uploadSingleChatFile(convId, files[i], {
          caption: i === 0 ? caption : "",
          topicName,
          isViewOnce,
          isSilent,
          replyToId: i === 0 ? replyToId : null,
          onProgress: (pct) => { els.uploadProgressBar.style.width = `${pct}%`; },
        });
      }
      clearReplyAndEdit();
      els.uploadModal.classList.add("hidden");
    } catch (err) {
      appBridge().showToast(err.message || "Media upload failed", "error");
    } finally {
      chatState.uploadBusy = false;
      els.uploadConfirm.disabled = false;
    }
  }

  // Voice recording in browser
  async function startVoiceRecording() {
    if (!chatState.activeConvId) return;
    if (isActiveConvMuted()) {
      appBridge().showToast("You are muted in this group", "warning");
      return;
    }
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia || typeof MediaRecorder === "undefined") {
      appBridge().showToast("Voice recording unavailable in this browser", "warning");
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mime = MediaRecorder.isTypeSupported("audio/webm") ? "audio/webm" : "";
      const recorder = mime ? new MediaRecorder(stream, { mimeType: mime }) : new MediaRecorder(stream);
      chatState.mediaStream = stream;
      chatState.mediaRecorder = recorder;
      chatState.recChunks = [];
      chatState.recCancelled = false;
      chatState.recStartedAt = Date.now();

      recorder.addEventListener("dataavailable", (e) => {
        if (e.data && e.data.size > 0) chatState.recChunks.push(e.data);
      });
      recorder.addEventListener("stop", async () => {
        clearInterval(chatState.recTimer);
        if (chatState.mediaStream) {
          chatState.mediaStream.getTracks().forEach((t) => t.stop());
          chatState.mediaStream = null;
        }
        els.recordingBar.classList.add("hidden");
        els.composerForm.classList.remove("hidden");
        if (chatState.recCancelled) return;
        const durationMs = Math.max(0, Date.now() - chatState.recStartedAt);
        const blob = new Blob(chatState.recChunks, { type: recorder.mimeType || "audio/webm" });
        if (blob.size <= 0) return;
        const ext = (recorder.mimeType || "").includes("ogg") ? "ogg" : "webm";
        const file = new File([blob], `voice_${Date.now()}.${ext}`, { type: blob.type || "audio/webm" });
        try {
          const conv = getConvById(chatState.activeConvId);
          await uploadSingleChatFile(chatState.activeConvId, file, {
            messageType: "VOICE",
            durationMs,
            topicName: isGroupConv(conv) ? getActiveTopicFilter(chatState.activeConvId) : "",
            replyToId: chatState.replyTarget ? chatState.replyTarget.id : null,
          });
          clearReplyAndEdit();
        } catch (err) {
          appBridge().showToast(err.message || "Voice upload failed", "error");
        }
      });

      recorder.start();
      els.composerForm.classList.add("hidden");
      els.recordingBar.classList.remove("hidden");
      els.recTime.textContent = "Recording 0:00";
      chatState.recTimer = setInterval(() => {
        els.recTime.textContent = `Recording ${formatDuration(Date.now() - chatState.recStartedAt)}`;
      }, 250);
    } catch (_) {
      appBridge().showToast("Microphone permission denied", "warning");
    }
  }

  function stopVoiceRecording(cancel) {
    chatState.recCancelled = Boolean(cancel);
    if (chatState.mediaRecorder && chatState.mediaRecorder.state !== "inactive") {
      chatState.mediaRecorder.stop();
    }
  }

  // Photo Gallery, View-Once, Video Modal
  function openPhotoGallery(convId, attId) {
    const msgs = chatState.messagesByConv.get(convId) || [];
    const photos = [];
    for (const m of msgs) {
      if (!m.isDeleted && (m.messageType === "IMAGE" || m.messageType === "GIF")) {
        const a = Array.isArray(m.attachments) ? m.attachments[0] : null;
        if (a && !a.isViewOnce) photos.push(a);
      }
    }
    chatState.galleryList = photos;
    chatState.galleryIndex = Math.max(0, photos.findIndex((a) => a.id === attId));
    chatState.activeViewOnceAtt = null;
    renderGalleryItem();
    els.mediaModal.classList.remove("hidden");
  }

  function renderGalleryItem() {
    const att = chatState.galleryList[chatState.galleryIndex];
    if (!att) return;
    els.mediaTitle.textContent = att.fileName;
    els.mediaMeta.textContent = chatState.galleryList.length > 1
      ? `${chatState.galleryIndex + 1} / ${chatState.galleryList.length}`
      : formatBytes(att.sizeBytes);
    els.mediaPrev.classList.toggle("hidden", chatState.galleryIndex <= 0);
    els.mediaNext.classList.toggle("hidden", chatState.galleryIndex >= chatState.galleryList.length - 1);
    els.mediaZoom.classList.remove("hidden");
    els.mediaDownload.classList.remove("hidden");
    els.mediaDownload.href = attUrl(att, true);
    els.mediaDownload.download = att.fileName;

    const img = document.createElement("img");
    img.className = "preview-media-img";
    img.src = attUrl(att);
    img.alt = att.fileName;
    img.addEventListener("click", () => img.classList.toggle("zoomed"));
    els.mediaBody.replaceChildren(img);
  }

  function openVideoModal(att) {
    chatState.galleryList = [];
    chatState.activeViewOnceAtt = null;
    els.mediaTitle.textContent = att.fileName;
    els.mediaMeta.textContent = formatBytes(att.sizeBytes);
    els.mediaPrev.classList.add("hidden");
    els.mediaNext.classList.add("hidden");
    els.mediaZoom.classList.add("hidden");
    els.mediaDownload.classList.remove("hidden");
    els.mediaDownload.href = attUrl(att, true);
    els.mediaDownload.download = att.fileName;

    const video = document.createElement("video");
    video.className = "preview-media-video";
    video.controls = true;
    video.autoplay = true;
    video.src = attUrl(att);
    els.mediaBody.replaceChildren(video);
    els.mediaModal.classList.remove("hidden");
  }

  function openViewOnceModal(att, msg) {
    chatState.galleryList = [];
    chatState.activeViewOnceAtt = att;
    els.mediaTitle.textContent = "View-Once Media";
    els.mediaMeta.textContent = "Disappears after viewing";
    els.mediaPrev.classList.add("hidden");
    els.mediaNext.classList.add("hidden");
    els.mediaZoom.classList.add("hidden");
    els.mediaDownload.classList.add("hidden");

    if (msg.messageType === "VIDEO") {
      const video = document.createElement("video");
      video.className = "preview-media-video";
      video.controls = true;
      video.autoplay = true;
      video.src = attUrl(att);
      els.mediaBody.replaceChildren(video);
    } else {
      const img = document.createElement("img");
      img.className = "preview-media-img";
      img.src = attUrl(att);
      img.alt = "View once media";
      els.mediaBody.replaceChildren(img);
    }
    els.mediaModal.classList.remove("hidden");
  }

  async function closeMediaModal() {
    els.mediaModal.classList.add("hidden");
    els.mediaBody.replaceChildren();
    if (chatState.activeViewOnceAtt) {
      const att = chatState.activeViewOnceAtt;
      chatState.activeViewOnceAtt = null;
      att.viewedByPeer = true;
      if (chatState.activeConvId) renderMessages(chatState.activeConvId, false);
      await appBridge().apiFetch(`/api/chat/attachments/${encodeURIComponent(att.id)}/view-once?peerId=${encodeURIComponent(chatState.peerId)}`, {
        method: "POST",
      }).catch(() => {});
    }
  }

  function openSendOptionsModal() {
    const conv = getConvById(chatState.activeConvId);
    const isGroup = isGroupConv(conv);
    els.sendOptsTopic.classList.toggle("hidden", !isGroup);
    els.sendOptsTopic.value = isGroup ? getActiveTopicFilter(conv.id) : "";

    const getTopic = () => (isGroup ? els.sendOptsTopic.value.trim().replace(/^#+/, "").slice(0, 32) : "");
    const frag = document.createDocumentFragment();
    const opts = [
      [CHAT_ICONS.bellOff, "Send silently", () => sendTextMessage({ isSilent: true, topicName: getTopic() })],
      [CHAT_ICONS.wifi, "Send when Host/Guest online", () => sendTextMessage({ sendWhenOnline: true, topicName: getTopic() })],
      [CHAT_ICONS.clock, "Schedule in 5 minutes", () => sendTextMessage({ scheduledForMs: Date.now() + 5 * 60000, topicName: getTopic() })],
      [CHAT_ICONS.clock, "Schedule in 15 minutes", () => sendTextMessage({ scheduledForMs: Date.now() + 15 * 60000, topicName: getTopic() })],
      [CHAT_ICONS.clock, "Schedule in 1 hour", () => sendTextMessage({ scheduledForMs: Date.now() + 60 * 60000, topicName: getTopic() })],
    ];
    if (isGroup) {
      opts.unshift([CHAT_ICONS.tag, "Send with #Topic now", () => sendTextMessage({ topicName: getTopic() })]);
    }
    for (const [iconFn, label, fn] of opts) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chat-menu-item";
      if (typeof iconFn === "function") btn.appendChild(iconFn());
      const span = document.createElement("span");
      span.textContent = label;
      btn.appendChild(span);
      btn.addEventListener("click", () => {
        els.sendOptsModal.classList.add("hidden");
        fn();
      });
      frag.appendChild(btn);
    }
    els.sendOptsList.replaceChildren(frag);
    els.sendOptsModal.classList.remove("hidden");
  }

  function openJoinGroupModal() {
    els.joinCodeInput.value = "";
    els.joinGroupModal.classList.remove("hidden");
    setTimeout(() => els.joinCodeInput.focus(), 50);
  }

  async function submitJoinGroup(rawCode) {
    const inviteCode = String(rawCode || "").trim().toUpperCase();
    if (!inviteCode || !chatState.peerId) return;
    try {
      const res = await appBridge().apiFetch("/api/chat/groups/join", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          inviteCode,
          peerId: chatState.peerId,
          guestName: chatState.guestName || "Guest",
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok || !data.conversation) {
        appBridge().showToast(data.error || "Invalid invite code", "error");
        return;
      }
      els.joinGroupModal.classList.add("hidden");
      upsertConversation(data.conversation);
      applyParticipantCache(data.conversation.id, data.participants, "MEMBER", false);
      renderConversationList();
      await openConversation(data.conversation.id);
      appBridge().showToast(`Joined ${data.conversation.title}`, "success");
    } catch (_) {
      appBridge().showToast("Failed to join group", "error");
    }
  }

  function renderGroupModalContent(convId) {
    const conv = getConvById(convId);
    if (!conv) return;
    const members = chatState.participantsByConv.get(convId) || [];
    const myRole = chatState.myRoleByConv.get(convId) || "MEMBER";
    const canManage = myRole === "ADMIN" || myRole === "HOST";

    applyAvatarStyle(els.groupAvatar, conv.title || "Group", conv.avatarColorIndex || 0, conv.avatarEmoji);
    els.groupModalTitle.textContent = conv.title || "Group";
    els.groupModalDesc.textContent = conv.description || `${members.length} members`;

    if (conv.inviteCode) {
      els.groupInviteCode.textContent = conv.inviteCode;
      els.groupInviteWrap.classList.remove("hidden");
    } else {
      els.groupInviteWrap.classList.add("hidden");
    }

    if (canManage) {
      els.groupEditEmoji.value = conv.avatarEmoji || "💬";
      els.groupEditTitle.value = conv.title || "";
      els.groupEditDesc.value = conv.description || "";
      els.groupEditForm.classList.remove("hidden");
    } else {
      els.groupEditForm.classList.add("hidden");
    }

    const frag = document.createDocumentFragment();
    for (const m of members) {
      const row = document.createElement("div");
      row.className = "chat-member-row";

      const av = document.createElement("div");
      av.className = "chat-avatar";
      applyAvatarStyle(av, m.displayName || m.peerId, m.avatarColorIndex || 0);

      const info = document.createElement("div");
      info.className = "chat-member-info";
      const nameEl = document.createElement("div");
      nameEl.className = "chat-member-name";
      nameEl.textContent = m.peerId === chatState.peerId ? `${m.displayName} (You)` : m.displayName;

      const subEl = document.createElement("div");
      subEl.className = "chat-member-sub";
      const roleBadge = document.createElement("span");
      roleBadge.className = "chat-role-badge";
      roleBadge.textContent = m.role || "MEMBER";
      subEl.appendChild(roleBadge);
      const stateText = document.createElement("span");
      stateText.textContent = `${m.isOnline ? "Online" : "Offline"}${m.isMuted ? " • Muted" : ""}`;
      subEl.appendChild(stateText);
      info.append(nameEl, subEl);
      row.append(av, info);

      if (canManage && m.role !== "HOST" && m.peerId !== chatState.peerId) {
        const actions = document.createElement("div");
        actions.className = "chat-member-actions";
        const muteBtn = document.createElement("button");
        muteBtn.type = "button";
        muteBtn.className = "btn btn-secondary btn-sm";
        muteBtn.textContent = m.isMuted ? "Unmute" : "Mute";
        muteBtn.addEventListener("click", () => toggleGroupMemberMute(convId, m.peerId, !m.isMuted));
        actions.appendChild(muteBtn);

        if (m.role !== "ADMIN") {
          const kickBtn = document.createElement("button");
          kickBtn.type = "button";
          kickBtn.className = "btn btn-secondary btn-sm danger-text";
          kickBtn.textContent = "Remove";
          kickBtn.addEventListener("click", () => kickGroupMember(convId, m.peerId));
          actions.appendChild(kickBtn);
        }
        row.appendChild(actions);
      }

      frag.appendChild(row);
    }
    els.groupMembersList.replaceChildren(frag);
  }

  async function openGroupInfoModal() {
    const convId = chatState.activeConvId;
    const conv = getConvById(convId);
    if (!conv || !isGroupConv(conv)) return;
    chatState.groupModalConvId = convId;
    renderGroupModalContent(convId);
    els.groupModal.classList.remove("hidden");
    await loadGroupParticipants(convId);
    if (chatState.groupModalConvId === convId && !els.groupModal.classList.contains("hidden")) {
      renderGroupModalContent(convId);
    }
  }

  async function saveGroupInfoEdits() {
    const convId = chatState.groupModalConvId;
    if (!convId || !chatState.peerId) return;
    try {
      const res = await appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(convId)}/group`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          peerId: chatState.peerId,
          actorName: chatState.guestName || "Admin",
          title: els.groupEditTitle.value.trim(),
          description: els.groupEditDesc.value.trim(),
          avatarEmoji: els.groupEditEmoji.value.trim() || "💬",
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        appBridge().showToast(data.error || "Could not update group", "error");
        return;
      }
      if (data.conversation) upsertConversation(data.conversation);
      renderConversationList();
      if (chatState.activeConvId === convId) updateThreadHeader();
      renderGroupModalContent(convId);
      appBridge().showToast("Group updated", "success");
    } catch (_) {
      appBridge().showToast("Failed to update group", "error");
    }
  }

  async function toggleGroupMemberMute(convId, targetPeerId, muted) {
    try {
      const res = await appBridge().apiFetch(
        `/api/chat/conversations/${encodeURIComponent(convId)}/members/${encodeURIComponent(targetPeerId)}/mute`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            peerId: chatState.peerId,
            actorName: chatState.guestName || "Admin",
            muted,
          }),
        },
      );
      if (res.ok) await loadGroupParticipants(convId);
      if (chatState.groupModalConvId === convId) renderGroupModalContent(convId);
    } catch (_) {}
  }

  async function kickGroupMember(convId, targetPeerId) {
    try {
      const res = await appBridge().apiFetch(
        `/api/chat/conversations/${encodeURIComponent(convId)}/members/${encodeURIComponent(targetPeerId)}/remove`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            peerId: chatState.peerId,
            actorName: chatState.guestName || "Admin",
            blockRejoin: false,
          }),
        },
      );
      if (res.ok) await loadGroupParticipants(convId);
      if (chatState.groupModalConvId === convId) renderGroupModalContent(convId);
    } catch (_) {}
  }

  async function leaveActiveGroup() {
    const convId = chatState.groupModalConvId || chatState.activeConvId;
    if (!convId || !chatState.peerId) return;
    try {
      const res = await appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(convId)}/leave`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          peerId: chatState.peerId,
          guestName: chatState.guestName || "Guest",
        }),
      });
      if (!res.ok) {
        appBridge().showToast("Unable to leave group", "error");
        return;
      }
      els.groupModal.classList.add("hidden");
      chatState.groupModalConvId = null;
      chatState.conversations = chatState.conversations.filter((c) => c.id !== convId);
      chatState.messagesByConv.delete(convId);
      chatState.participantsByConv.delete(convId);
      if (chatState.activeConvId === convId) closeConversationActivePane();
      else renderConversationList();
      appBridge().showToast("Left group", "info");
    } catch (_) {
      appBridge().showToast("Failed to leave group", "error");
    }
  }

  function openAutoDeleteModal() {
    const conv = chatState.conversations.find((c) => c.id === chatState.activeConvId);
    const cur = conv ? conv.autoDeleteSeconds || 0 : 0;
    const frag = document.createDocumentFragment();
    for (const [sec, label] of AUTO_DELETE_PRESETS) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chat-menu-item";
      btn.textContent = sec === cur ? `✓ ${label}` : label;
      btn.addEventListener("click", async () => {
        els.autoDeleteModal.classList.add("hidden");
        if (!conv) return;
        if (!sendWsJson({ type: "set_auto_delete", conversationId: conv.id, autoDeleteSeconds: sec })) {
          await appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(conv.id)}/auto-delete`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ peerId: chatState.peerId, autoDeleteSeconds: sec }),
          }).catch(() => {});
        }
      });
      frag.appendChild(btn);
    }
    els.autoDeleteList.replaceChildren(frag);
    els.autoDeleteModal.classList.remove("hidden");
  }

  function openForwardModal(msgIds) {
    chatState.forwardMessageIds = msgIds;
    const frag = document.createDocumentFragment();
    for (const c of chatState.conversations) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chat-menu-item";
      btn.textContent = c.title || chatState.hostName;
      btn.addEventListener("click", async () => {
        els.forwardModal.classList.add("hidden");
        const ids = chatState.forwardMessageIds.slice();
        chatState.forwardMessageIds = [];
        if (ids.length === 0) return;
        if (!sendWsJson({ type: "forward_messages", targetConversationId: c.id, messageIds: ids })) {
          await appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(c.id)}/forward`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ peerId: chatState.peerId, senderName: chatState.guestName, messageIds: ids }),
          }).catch(() => {});
        }
        appBridge().showToast("Forwarded", "success");
      });
      frag.appendChild(btn);
    }
    els.forwardList.replaceChildren(frag);
    els.forwardModal.classList.remove("hidden");
  }

  async function runThreadSearch(q) {
    chatState.threadSearchQuery = q;
    const convId = chatState.activeConvId;
    if (!convId || !q.trim()) {
      chatState.threadSearchMatches = [];
      chatState.threadSearchCursor = 0;
      els.threadSearchCount.textContent = "0/0";
      if (convId) renderMessages(convId, false);
      return;
    }
    try {
      const res = await appBridge().apiFetch(
        `/api/chat/conversations/${encodeURIComponent(convId)}/search?peerId=${encodeURIComponent(chatState.peerId)}&q=${encodeURIComponent(q.trim())}`,
      );
      if (res.ok) {
        const data = await res.json();
        chatState.threadSearchMatches = Array.isArray(data.messages) ? data.messages : [];
      }
    } catch (_) {
      chatState.threadSearchMatches = [];
    }
    chatState.threadSearchCursor = 0;
    const total = chatState.threadSearchMatches.length;
    els.threadSearchCount.textContent = total > 0 ? `1/${total}` : "0/0";
    renderMessages(convId, false);
    if (total > 0) jumpToMessage(chatState.threadSearchMatches[0].id);
  }

  function emitTyping(isTyping) {
    const convId = chatState.activeConvId;
    if (!convId || chatState.wsState !== "live") return;
    if (chatState.isSendingTyping === isTyping && isTyping) return;
    chatState.isSendingTyping = isTyping;
    sendWsJson({ type: "typing", conversationId: convId, isTyping });
  }

  function autoResizeComposer() {
    els.composerInput.style.height = "auto";
    els.composerInput.style.height = `${Math.min(130, els.composerInput.scrollHeight)}px`;
  }

  function updateSendButtonState() {
    const hasText = Boolean(els.composerInput.value.trim());
    els.sendBtn.disabled = !hasText;
    els.sendOptsBtn.classList.toggle("hidden", !hasText || Boolean(chatState.editTarget));
    els.voiceBtn.classList.toggle("hidden", hasText || Boolean(chatState.editTarget));
  }

  async function toggleConvAction(action) {
    const convId = chatState.activeConvId;
    if (!convId || !chatState.peerId) return;
    try {
      const res = await appBridge().apiFetch(`/api/chat/conversations/${encodeURIComponent(convId)}/${action}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ peerId: chatState.peerId }),
      });
      if (!res.ok) return;
      const data = await res.json();
      if (data.conversation) {
        const idx = chatState.conversations.findIndex((c) => c.id === convId);
        if (idx >= 0) chatState.conversations[idx] = data.conversation;
        chatState.conversations.sort((a, b) => {
          if (Boolean(a.isPinned) !== Boolean(b.isPinned)) return a.isPinned ? -1 : 1;
          return (b.lastMessageAtMs || 0) - (a.lastMessageAtMs || 0);
        });
        updateThreadHeader();
        renderConversationList();
      }
    } catch (_) {}
  }

  async function deleteActiveConversation() {
    const convId = chatState.activeConvId;
    if (!convId || !chatState.peerId) return;
    if (!window.confirm("Delete this chat history?")) return;
    try {
      const res = await appBridge().apiFetch(
        `/api/chat/conversations/${encodeURIComponent(convId)}?peerId=${encodeURIComponent(chatState.peerId)}`,
        { method: "DELETE" },
      );
      if (!res.ok) return;
      chatState.conversations = chatState.conversations.filter((c) => c.id !== convId);
      chatState.messagesByConv.delete(convId);
      closeConversationMobile();
      renderConversationList();
      appBridge().showToast("Chat deleted", "info");
    } catch (_) {}
  }

  function openProfileModal() {
    els.profileInput.value = chatState.guestName || "";
    els.profileModal.classList.remove("hidden");
    setTimeout(() => els.profileInput.focus(), 60);
  }

  function closeProfileModal() {
    storageSet(STORAGE_GUEST_NAMED, "1");
    els.profileModal.classList.add("hidden");
  }

  async function saveGuestName(rawName) {
    const clean = rawName.trim().slice(0, 36);
    if (!clean) return;
    chatState.guestName = clean;
    storageSet(STORAGE_GUEST_NAME, clean);
    storageSet(STORAGE_GUEST_NAMED, "1");
    els.myName.textContent = clean;
    closeProfileModal();

    if (sendWsJson({ type: "update_profile", guestName: clean })) {
      appBridge().showToast("Display name updated", "success");
      return;
    }
    try {
      await appBridge().apiFetch("/api/chat/profile", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ peerId: chatState.peerId, guestName: clean }),
      });
      appBridge().showToast("Display name updated", "success");
    } catch (_) {}
  }

  function bindEvents() {
    els.searchInput.addEventListener("input", () => {
      chatState.search = els.searchInput.value;
      renderConversationList();
    });

    document.querySelectorAll(".chip[data-chat-filter]").forEach((chip) => {
      chip.addEventListener("click", () => {
        chatState.filter = chip.dataset.chatFilter || "ALL";
        document.querySelectorAll(".chip[data-chat-filter]").forEach((btn) => {
          const active = btn === chip;
          btn.classList.toggle("active", active);
          btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        renderConversationList();
      });
    });

    els.backBtn.addEventListener("click", closeConversationMobile);
    els.pinBtn.addEventListener("click", () => toggleConvAction("pin"));
    els.muteBtn.addEventListener("click", () => toggleConvAction("mute"));
    els.archiveBtn.addEventListener("click", () => toggleConvAction("archive"));
    els.deleteBtn.addEventListener("click", deleteActiveConversation);
    els.autoDeleteBtn.addEventListener("click", openAutoDeleteModal);

    els.threadSearchBtn.addEventListener("click", () => {
      chatState.threadSearchOpen = !chatState.threadSearchOpen;
      els.threadSearchBar.classList.toggle("hidden", !chatState.threadSearchOpen);
      if (chatState.threadSearchOpen) {
        els.threadSearchInput.focus();
      } else {
        els.threadSearchInput.value = "";
        runThreadSearch("");
      }
    });
    els.threadSearchClose.addEventListener("click", () => {
      chatState.threadSearchOpen = false;
      els.threadSearchBar.classList.add("hidden");
      els.threadSearchInput.value = "";
      runThreadSearch("");
    });
    els.threadSearchInput.addEventListener("input", () => runThreadSearch(els.threadSearchInput.value));
    els.threadSearchPrev.addEventListener("click", () => {
      const m = chatState.threadSearchMatches;
      if (!m.length) return;
      chatState.threadSearchCursor = (chatState.threadSearchCursor - 1 + m.length) % m.length;
      els.threadSearchCount.textContent = `${chatState.threadSearchCursor + 1}/${m.length}`;
      jumpToMessage(m[chatState.threadSearchCursor].id);
    });
    els.threadSearchNext.addEventListener("click", () => {
      const m = chatState.threadSearchMatches;
      if (!m.length) return;
      chatState.threadSearchCursor = (chatState.threadSearchCursor + 1) % m.length;
      els.threadSearchCount.textContent = `${chatState.threadSearchCursor + 1}/${m.length}`;
      jumpToMessage(m[chatState.threadSearchCursor].id);
    });

    els.pinnedJumpBtn.addEventListener("click", () => {
      const pinned = chatState.pinnedByConv.get(chatState.activeConvId) || [];
      if (pinned.length > 0) jumpToMessage(pinned[pinned.length - 1].id);
    });
    els.pinnedUnpinBtn.addEventListener("click", () => {
      const pinned = chatState.pinnedByConv.get(chatState.activeConvId) || [];
      if (pinned.length > 0) togglePinMessage(pinned[pinned.length - 1].id, false);
    });

    els.selectCancelBtn.addEventListener("click", () => {
      chatState.selectedIds.clear();
      updateSelectionBar();
      if (chatState.activeConvId) renderMessages(chatState.activeConvId, false);
    });
    els.selectCopyBtn.addEventListener("click", async () => {
      const list = chatState.messagesByConv.get(chatState.activeConvId) || [];
      const text = list.filter((m) => chatState.selectedIds.has(m.id) && m.body).map((m) => m.body).join("\n");
      if (text) {
        await appBridge().copyTextSafe(text);
        appBridge().showToast("Copied selected", "success");
      }
      chatState.selectedIds.clear();
      updateSelectionBar();
      renderMessages(chatState.activeConvId, false);
    });
    els.selectForwardBtn.addEventListener("click", () => {
      const ids = Array.from(chatState.selectedIds);
      chatState.selectedIds.clear();
      updateSelectionBar();
      renderMessages(chatState.activeConvId, false);
      openForwardModal(ids);
    });
    els.selectDeleteBtn.addEventListener("click", () => {
      const ids = Array.from(chatState.selectedIds);
      chatState.selectedIds.clear();
      updateSelectionBar();
      ids.forEach((id) => deleteMessage(id, "self"));
    });

    els.loadOlderBtn.addEventListener("click", () => {
      if (chatState.activeConvId) loadConversationMessages(chatState.activeConvId, true);
    });

    els.messagesScroll.addEventListener("scroll", () => {
      const dist = els.messagesScroll.scrollHeight - els.messagesScroll.scrollTop - els.messagesScroll.clientHeight;
      els.scrollLatestBtn.classList.toggle("hidden", dist < 140);
    });
    els.scrollLatestBtn.addEventListener("click", () => {
      els.messagesScroll.scrollTo({ top: els.messagesScroll.scrollHeight, behavior: "smooth" });
      els.scrollLatestBtn.classList.add("hidden");
    });

    // Drag-drop & clipboard paste onto chat
    if (els.threadPane) {
      els.threadPane.addEventListener("dragover", (e) => {
        if (!chatState.activeConvId) return;
        e.preventDefault();
        els.dropOverlay.classList.remove("hidden");
      });
      els.threadPane.addEventListener("dragleave", (e) => {
        if (!els.threadPane.contains(e.relatedTarget)) els.dropOverlay.classList.add("hidden");
      });
      els.threadPane.addEventListener("drop", (e) => {
        e.preventDefault();
        els.dropOverlay.classList.add("hidden");
        if (chatState.activeConvId && e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
          openUploadModal(e.dataTransfer.files);
        }
      });
    }

    els.composerInput.addEventListener("paste", (e) => {
      const items = e.clipboardData && e.clipboardData.items;
      if (!items || !chatState.activeConvId) return;
      const pastedFiles = [];
      for (const item of items) {
        if (item.kind === "file") {
          const f = item.getAsFile();
          if (f) pastedFiles.push(f);
        }
      }
      if (pastedFiles.length > 0) {
        e.preventDefault();
        openUploadModal(pastedFiles);
      }
    });

    els.replyCancelBtn.addEventListener("click", clearReplyAndEdit);
    els.emojiBtn.addEventListener("click", () => {
      els.stickerTray.classList.toggle("hidden");
      renderStickerAndEmojiTray();
    });
    document.querySelectorAll(".chip[data-tray-tab]").forEach((tabBtn) => {
      tabBtn.addEventListener("click", () => {
        const isStickers = tabBtn.dataset.trayTab === "stickers";
        document.querySelectorAll(".chip[data-tray-tab]").forEach((b) => b.classList.toggle("active", b === tabBtn));
        els.stickerGrid.classList.toggle("hidden", !isStickers);
        els.emojiGrid.classList.toggle("hidden", isStickers);
      });
    });

    els.attachBtn.addEventListener("click", () => els.fileInput.click());
    els.fileInput.addEventListener("change", () => {
      if (els.fileInput.files && els.fileInput.files.length > 0) openUploadModal(els.fileInput.files);
      els.fileInput.value = "";
    });

    els.sendOptsBtn.addEventListener("click", openSendOptionsModal);
    els.voiceBtn.addEventListener("click", startVoiceRecording);
    els.recCancelBtn.addEventListener("click", () => stopVoiceRecording(true));
    els.recSendBtn.addEventListener("click", () => stopVoiceRecording(false));

    els.composerInput.addEventListener("input", () => {
      autoResizeComposer();
      updateSendButtonState();
      if (els.composerInput.value.trim() && !chatState.editTarget) {
        emitTyping(true);
        clearTimeout(chatState.typingSendTimer);
        chatState.typingSendTimer = setTimeout(() => emitTyping(false), 2000);
      } else {
        emitTyping(false);
      }
    });

    els.composerInput.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && !e.shiftKey && window.innerWidth >= 840) {
        e.preventDefault();
        sendTextMessage();
      }
    });
    els.composerForm.addEventListener("submit", (e) => {
      e.preventDefault();
      sendTextMessage();
    });

    els.menuClose.addEventListener("click", closeMessageMenu);
    els.msgMenu.addEventListener("click", (e) => { if (e.target === els.msgMenu) closeMessageMenu(); });
    els.uploadCancel.addEventListener("click", () => { if (!chatState.uploadBusy) els.uploadModal.classList.add("hidden"); });
    els.uploadModal.addEventListener("click", (e) => { if (e.target === els.uploadModal && !chatState.uploadBusy) els.uploadModal.classList.add("hidden"); });
    els.uploadConfirm.addEventListener("click", confirmUploadModal);
    els.sendOptsClose.addEventListener("click", () => els.sendOptsModal.classList.add("hidden"));
    els.sendOptsModal.addEventListener("click", (e) => { if (e.target === els.sendOptsModal) els.sendOptsModal.classList.add("hidden"); });
    els.autoDeleteClose.addEventListener("click", () => els.autoDeleteModal.classList.add("hidden"));
    els.autoDeleteModal.addEventListener("click", (e) => { if (e.target === els.autoDeleteModal) els.autoDeleteModal.classList.add("hidden"); });
    els.forwardClose.addEventListener("click", () => els.forwardModal.classList.add("hidden"));
    els.forwardModal.addEventListener("click", (e) => { if (e.target === els.forwardModal) els.forwardModal.classList.add("hidden"); });
    els.mediaClose.addEventListener("click", closeMediaModal);
    els.mediaModal.addEventListener("click", (e) => { if (e.target === els.mediaModal) closeMediaModal(); });
    els.mediaPrev.addEventListener("click", () => {
      if (chatState.galleryIndex > 0) { chatState.galleryIndex -= 1; renderGalleryItem(); }
    });
    els.mediaNext.addEventListener("click", () => {
      if (chatState.galleryIndex < chatState.galleryList.length - 1) { chatState.galleryIndex += 1; renderGalleryItem(); }
    });
    els.mediaZoom.addEventListener("click", () => {
      const img = els.mediaBody.querySelector("img");
      if (img) img.classList.toggle("zoomed");
    });

    const keepComposerFocus = (e) => {
      if (document.activeElement === els.composerInput) e.preventDefault();
    };
    els.sendBtn.addEventListener("mousedown", keepComposerFocus);
    els.emojiBtn.addEventListener("mousedown", keepComposerFocus);
    els.emojiGrid.addEventListener("mousedown", keepComposerFocus);
    els.stickerGrid.addEventListener("mousedown", keepComposerFocus);

    const headerPeerTrigger = () => {
      const conv = getConvById(chatState.activeConvId);
      if (isGroupConv(conv)) openGroupInfoModal();
    };
    if (els.peerAvatar) els.peerAvatar.addEventListener("click", headerPeerTrigger);
    if (els.peerTitle && els.peerTitle.parentElement) {
      els.peerTitle.parentElement.addEventListener("click", headerPeerTrigger);
    }

    els.profileBtn.addEventListener("click", openProfileModal);
    els.profileCancel.addEventListener("click", closeProfileModal);
    els.profileModal.addEventListener("click", (e) => { if (e.target === els.profileModal) closeProfileModal(); });
    els.profileForm.addEventListener("submit", (e) => { e.preventDefault(); saveGuestName(els.profileInput.value); });

    els.joinGroupBtn.addEventListener("click", openJoinGroupModal);
    els.joinGroupCancel.addEventListener("click", () => els.joinGroupModal.classList.add("hidden"));
    els.joinGroupModal.addEventListener("click", (e) => { if (e.target === els.joinGroupModal) els.joinGroupModal.classList.add("hidden"); });
    els.joinGroupForm.addEventListener("submit", (e) => {
      e.preventDefault();
      submitJoinGroup(els.joinCodeInput.value);
    });

    els.threadGroupBtn.addEventListener("click", openGroupInfoModal);
    els.groupCloseBtn.addEventListener("click", () => {
      chatState.groupModalConvId = null;
      els.groupModal.classList.add("hidden");
    });
    els.groupModal.addEventListener("click", (e) => {
      if (e.target === els.groupModal) {
        chatState.groupModalConvId = null;
        els.groupModal.classList.add("hidden");
      }
    });
    els.groupCopyCode.addEventListener("click", async () => {
      const code = els.groupInviteCode.textContent;
      if (code) {
        const ok = await appBridge().copyTextSafe(code);
        appBridge().showToast(ok ? "Invite code copied" : "Copy unavailable", ok ? "success" : "error");
      }
    });
    els.groupEditForm.addEventListener("submit", (e) => {
      e.preventDefault();
      saveGroupInfoEdits();
    });
    els.groupLeaveBtn.addEventListener("click", leaveActiveGroup);

    document.addEventListener("keydown", (e) => {
      if (!chatState.active) return;
      if (!els.mediaModal.classList.contains("hidden")) {
        if (e.key === "ArrowLeft" && chatState.galleryIndex > 0) {
          chatState.galleryIndex -= 1;
          renderGalleryItem();
          return;
        }
        if (e.key === "ArrowRight" && chatState.galleryIndex < chatState.galleryList.length - 1) {
          chatState.galleryIndex += 1;
          renderGalleryItem();
          return;
        }
      }
      if (e.key !== "Escape") return;
      if (!els.msgMenu.classList.contains("hidden")) { closeMessageMenu(); return; }
      if (!els.mediaModal.classList.contains("hidden")) { closeMediaModal(); return; }
      if (!els.uploadModal.classList.contains("hidden")) { if (!chatState.uploadBusy) els.uploadModal.classList.add("hidden"); return; }
      if (!els.sendOptsModal.classList.contains("hidden")) { els.sendOptsModal.classList.add("hidden"); return; }
      if (!els.autoDeleteModal.classList.contains("hidden")) { els.autoDeleteModal.classList.add("hidden"); return; }
      if (!els.forwardModal.classList.contains("hidden")) { els.forwardModal.classList.add("hidden"); return; }
      if (!els.profileModal.classList.contains("hidden")) { closeProfileModal(); return; }
      if (!els.joinGroupModal.classList.contains("hidden")) { els.joinGroupModal.classList.add("hidden"); return; }
      if (!els.groupModal.classList.contains("hidden")) { chatState.groupModalConvId = null; els.groupModal.classList.add("hidden"); return; }
      if (!els.stickerTray.classList.contains("hidden")) { els.stickerTray.classList.add("hidden"); return; }
      if (chatState.threadSearchOpen) {
        chatState.threadSearchOpen = false;
        els.threadSearchBar.classList.add("hidden");
        els.threadSearchInput.value = "";
        runThreadSearch("");
      }
    });

    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible" && chatState.active && chatState.activeConvId) {
        const list = chatState.messagesByConv.get(chatState.activeConvId) || [];
        const newest = list[list.length - 1];
        if (newest) sendReadReceipt(chatState.activeConvId, newest.createdAtMs);
      }
    });
  }

  window.LocalShareChat = {
    activate({ statusData }) {
      const wasActive = chatState.active;
      chatState.active = true;
      chatState.kicked = false;
      if (statusData && statusData.wsPort && chatState.wsPort !== statusData.wsPort) {
        chatState.wsPort = statusData.wsPort;
      }
      if (!wasActive || !chatState.bootstrapped) {
        bootstrapChat(statusData);
      } else if (!chatState.ws || chatState.ws.readyState !== WebSocket.OPEN) {
        connectWebSocket();
      }
    },

    deactivate() {
      if (!chatState.active) return;
      chatState.active = false;
      chatState.intentionalClose = true;
      stopVoiceRecording(true);
      clearTimeout(chatState.reconnectTimer);
      stopHeartbeat();
      if (chatState.ws) {
        try { chatState.ws.close(1000, "Mode switched"); } catch (_) {}
        chatState.ws = null;
      }
      setWsState("offline");
    },
  };

  bindEvents();
})();
