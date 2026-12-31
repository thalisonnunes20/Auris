const I18N = {
  "en-US": {
    navAll: "All Music",
    navDiscover: "Discover",
    navFavorites: "Liked Songs",
    navHistory: "History",
    navPlaylists: "Playlists",
    navLibrary: "Local Folder",
    navUpload: "Uploads",
    navManage: "Manage",
    scanBtn: "Scan library",
    accountBtn: "Account / Register",
    importFileBtn: "Import .json / .csv",
    playAll: "Play all",
    shuffle: "Shuffle",
    searchBtn: "Search",
    backBtn: "Back",
    ytTitle: "Download YouTube link to server",
    ytBtn: "Download to server",
    spTitle: "Import public Spotify playlist or track",
    spBtn: "Save playlist",
    upTitle: "Upload audio files from computer",
    dropTitle: "Click to browse or drag audio files here",
    dropSub: "Upload one or multiple tracks at once",
    clearBtn: "Clear",
    upBtn: "Upload files",
    manageSettingsTitle: "Server Settings",
    manageSettingsSub: "Control access and public registration",
    allowRegLabel: "Allow public registration",
    allowRegHint: "When disabled, only admins can create new accounts.",
    manageUsersTitle: "User Management",
    manageUsersSub: "Create accounts, promote admins, or remove access",
    createUserBtn: "Create user",
    manageLibTitle: "Library & Uploads",
    manageLibSub: "Edit metadata or remove uploaded tracks",
    chipAll: "All",
    chipUploads: "Uploads",
    chipLocal: "Local",
    managePlaylistsTitle: "Playlists",
    managePlaylistsSub: "Manage imported and synced playlists",
    searchPlaceholder: "Filter tracks...",
    thisPc: "This PC",
    remoteSent: (dev) => `Sent to ${dev}`,
    statsFmt: (n, sz) => `${n} track(s) • ${sz}`,
    tabs: {
      all: { index: 0, title: "All Music", subtitle: "All server folders combined into a single queue.", emptyTitle: "Your library is empty", emptyHint: "Discover tracks, download YouTube links, upload files, or drop audio into data/library/." },
      catalog: { index: 1, title: "Discover", subtitle: "Search tracks, albums, and artists — play on PC or send to your phone.", emptyTitle: "Search any song, album, or artist", emptyHint: "Type above to explore the catalog with official covers." },
      favorites: { index: 2, title: "Liked Songs", subtitle: "Synced favorites across Web and your Auris Android app.", emptyTitle: "No liked songs yet", emptyHint: "Tap the heart on any track to sync it here." },
      history: { index: 3, title: "History", subtitle: "Recently played tracks synced across Web and your Android app.", emptyTitle: "No history yet", emptyHint: "Play any song on the app or Web to see it here." },
      playlists: { index: 4, title: "Playlists", subtitle: "Spotify and YouTube Music playlists synced from your app or imported here.", emptyTitle: "", emptyHint: "" },
      spotify: { index: 4, title: "Spotify", subtitle: "Public playlists imported by link and audio in data/media/spotify/.", emptyTitle: "No tracks in spotify/ yet", emptyHint: "Paste a playlist link above and save tracks to your server." },
      youtube: { index: 5, title: "YouTube", subtitle: "Audio downloaded directly into data/media/youtube/.", emptyTitle: "No YouTube downloads yet", emptyHint: "Paste a YouTube link above to download straight to your server." },
      library: { index: 6, title: "Local Folder", subtitle: "Files placed manually in data/library/ (supports subfolders).", emptyTitle: "No files in data/library/", emptyHint: "Drop audio files into data/library/ and click \"Scan library/\"." },
      upload: { index: 7, title: "Uploads", subtitle: "Files uploaded from browser or phone into data/media/uploads/.", emptyTitle: "No uploads yet", emptyHint: "Drag audio files into the dropzone above." },
      manage: { index: 8, title: "Manage", subtitle: "Users, registration, uploaded tracks, and playlists.", emptyTitle: "", emptyHint: "" },
    },
  },
  "pt-BR": {
    navAll: "Todas as Músicas",
    navDiscover: "Descobrir",
    navFavorites: "Músicas Curtidas",
    navHistory: "Histórico",
    navPlaylists: "Playlists",
    navLibrary: "Pasta Local",
    navUpload: "Uploads",
    navManage: "Gerenciar",
    scanBtn: "Escanear biblioteca",
    accountBtn: "Conta / Cadastrar",
    importFileBtn: "Importar .json / .csv",
    playAll: "Tocar tudo",
    shuffle: "Aleatório",
    searchBtn: "Buscar",
    backBtn: "Voltar",
    ytTitle: "Baixar link do YouTube no servidor",
    ytBtn: "Baixar no servidor",
    spTitle: "Importar playlist ou faixa pública do Spotify",
    spBtn: "Salvar playlist",
    upTitle: "Enviar arquivos de áudio do computador",
    dropTitle: "Clique ou arraste arquivos de áudio aqui",
    dropSub: "Envie uma ou várias músicas de uma só vez",
    clearBtn: "Limpar",
    upBtn: "Enviar arquivos",
    manageSettingsTitle: "Configurações do Servidor",
    manageSettingsSub: "Controle de acesso e cadastro público",
    allowRegLabel: "Permitir cadastro público",
    allowRegHint: "Quando desativado, apenas administradores podem criar novas contas.",
    manageUsersTitle: "Gerenciar Usuários",
    manageUsersSub: "Criar contas, promover administradores ou remover acesso",
    createUserBtn: "Criar usuário",
    manageLibTitle: "Biblioteca e Uploads",
    manageLibSub: "Editar metadados ou remover músicas enviadas",
    chipAll: "Todas",
    chipUploads: "Uploads",
    chipLocal: "Local",
    managePlaylistsTitle: "Playlists",
    managePlaylistsSub: "Gerenciar playlists importadas e sincronizadas",
    searchPlaceholder: "Filtrar músicas...",
    thisPc: "Este PC",
    remoteSent: (dev) => `Enviado para ${dev}`,
    statsFmt: (n, sz) => `${n} faixa(s) • ${sz}`,
    tabs: {
      all: { index: 0, title: "Todas as Músicas", subtitle: "Todas as pastas do servidor combinadas em uma única fila.", emptyTitle: "Sua biblioteca está vazia", emptyHint: "Busque em Descobrir, baixe do YouTube, envie arquivos ou jogue em data/library/." },
      catalog: { index: 1, title: "Descobrir", subtitle: "Busque músicas, álbuns e artistas — toque no PC ou mande direto para o celular.", emptyTitle: "Busque qualquer música, álbum ou artista", emptyHint: "Digite acima para explorar o catálogo com capas oficiais." },
      favorites: { index: 2, title: "Músicas Curtidas", subtitle: "Favoritas sincronizadas entre o navegador e o app Android.", emptyTitle: "Nenhuma música curtida ainda", emptyHint: "Toque no coração em qualquer música para sincronizar aqui." },
      history: { index: 3, title: "Histórico", subtitle: "Músicas reproduzidas recentemente entre o Web e o app Android.", emptyTitle: "Nenhum histórico ainda", emptyHint: "Toque qualquer música no app ou no Web para aparecer aqui." },
      playlists: { index: 4, title: "Playlists", subtitle: "Playlists do Spotify e YouTube Music sincronizadas do app ou importadas aqui.", emptyTitle: "", emptyHint: "" },
      spotify: { index: 4, title: "Spotify", subtitle: "Playlists públicas importadas por link e áudios em data/media/spotify/.", emptyTitle: "Nenhuma música na pasta spotify/", emptyHint: "Cole o link de uma playlist acima para salvar." },
      youtube: { index: 5, title: "YouTube", subtitle: "Áudios baixados por link em data/media/youtube/.", emptyTitle: "Nenhum download do YouTube ainda", emptyHint: "Cole um link do YouTube acima para baixar para o servidor." },
      library: { index: 6, title: "Pasta Local", subtitle: "Arquivos colocados manualmente em data/library/ (suporta subpastas).", emptyTitle: "Nenhum arquivo em data/library/", emptyHint: "Copie músicas para data/library/ e clique em \"Escanear library/\"." },
      upload: { index: 7, title: "Uploads", subtitle: "Músicas enviadas pelo navegador ou app em data/media/uploads/.", emptyTitle: "Nenhum upload recebido ainda", emptyHint: "Arraste arquivos para a área acima." },
      manage: { index: 8, title: "Gerenciar", subtitle: "Usuários, cadastro, músicas enviadas e playlists.", emptyTitle: "", emptyHint: "" },
    },
  },
};

const SVG = {
  music: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
  wave: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M4 10v4"/><path d="M8 6v12"/><path d="M12 9v6"/><path d="M16 4v16"/><path d="M20 10v4"/></svg>',
  heart: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>',
  heartOutline: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>',
  download: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v12"/><path d="m7 11 5 5 5-5"/><path d="M4 20h16"/></svg>',
  trash: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18"/><path d="M8 6V4h8v2"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/></svg>',
  sync: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.64-6.36"/><path d="M21 3v6h-6"/></svg>',
  pc: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/></svg>',
  phone: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="2" width="14" height="20" rx="2"/><line x1="12" y1="18" x2="12.01" y2="18"/></svg>',
  edit: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg>',
  share: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><line x1="8.59" y1="13.51" x2="15.42" y2="17.49"/><line x1="15.41" y1="6.51" x2="8.59" y2="10.49"/></svg>',
};

const state = {
  lang: localStorage.getItem("auris_lang") || "en-US",
  token: localStorage.getItem("auris_token") || "",
  authMode: "login",
  allowRegistration: true,
  user: null,
  tab: "all",
  tracks: [],
  allTracks: [],
  favorites: [],
  favoriteIds: new Set(),
  history: [],
  playlists: [],
  syncedPlaylists: [],
  catalogTracks: [],
  catalogAlbums: [],
  catalogArtists: [],
  catalogDetailTitle: "",
  devices: [],
  targetDevice: "pc",
  queue: [],
  currentIndex: -1,
  shuffle: false,
  repeatMode: "off",
  selectedFiles: [],
  manageSource: "all",
  adminUsers: [],
  adminNewRole: "user",
};

const el = (id) => document.getElementById(id);
const audio = el("audio-el");
const t = () => I18N[state.lang] || I18N["en-US"];

function toast(msg) {
  const node = el("toast");
  node.textContent = msg;
  node.classList.remove("hidden");
  clearTimeout(window.__toastTimer);
  window.__toastTimer = setTimeout(() => node.classList.add("hidden"), 3200);
}

function fmtTime(sec) {
  if (!Number.isFinite(sec) || sec <= 0) return "0:00";
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${m}:${String(s).padStart(2, "0")}`;
}

function fmtSize(bytes) {
  if (!bytes) return "";
  const mb = bytes / (1024 * 1024);
  return mb >= 1 ? `${mb.toFixed(1)} MB` : `${Math.round(bytes / 1024)} KB`;
}

function authHeaders(extra = {}) {
  const h = { ...extra };
  if (state.token) h["X-API-Key"] = state.token;
  return h;
}

function mediaUrl(path) {
  const q = state.token ? `?token=${encodeURIComponent(state.token)}` : "";
  return `${path}${q}`;
}

async function apiFetch(url, options = {}) {
  const resp = await fetch(url, {
    ...options,
    credentials: "same-origin",
    headers: authHeaders(options.headers || {}),
  });
  if (resp.status === 401) {
    el("auth-overlay").classList.remove("hidden");
    throw new Error("Authentication required");
  }
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok) throw new Error(data.detail || `HTTP ${resp.status}`);
  return data;
}

function moveNavIndicator(btn) {
  const ind = el("nav-indicator");
  if (!ind || !btn) return;
  ind.style.transform = `translateY(${btn.offsetTop}px)`;
  ind.style.height = `${btn.offsetHeight}px`;
}

function applyLanguage(lang) {
  state.lang = I18N[lang] ? lang : "en-US";
  localStorage.setItem("auris_lang", state.lang);
  document.documentElement.lang = state.lang;
  const dict = t();
  document.querySelectorAll("[data-i18n]").forEach((node) => {
    const key = node.getAttribute("data-i18n");
    if (dict[key]) node.textContent = dict[key];
  });
  document.querySelectorAll(".lang-btn").forEach((b) => b.classList.toggle("active", b.dataset.lang === state.lang));
  el("lang-switch")?.classList.toggle("is-second", state.lang === "pt-BR");
  el("search-input").placeholder = dict.searchPlaceholder;
  const meta = dict.tabs[state.tab] || dict.tabs.all;
  el("view-title").textContent = meta.title;
  el("view-subtitle").textContent = meta.subtitle;
  renderDeviceOptions();
  renderCurrentList();
}

function updateCounts() {
  const seenPl = new Set([...(state.syncedPlaylists || []).map((p) => p.id), ...(state.playlists || []).map((p) => p.id)]);
  const counts = { all: state.allTracks.length, spotify: 0, youtube: 0, library: 0, upload: 0, favorites: state.favorites.length, history: (state.history || []).length, playlists: seenPl.size };
  state.allTracks.forEach((tr) => {
    const src = (tr.source || "upload").toLowerCase();
    if (counts[src] !== undefined) counts[src]++;
  });
  Object.keys(counts).forEach((k) => {
    const n = el(`count-${k}`);
    if (n) n.textContent = String(counts[k]);
  });
}

async function boot() {
  document.querySelectorAll(".lang-btn").forEach((b) => { b.onclick = () => applyLanguage(b.dataset.lang); });
  applyLanguage(state.lang);
  requestAnimationFrame(() => moveNavIndicator(document.querySelector(".nav-btn.active")));
  window.addEventListener("resize", () => moveNavIndicator(document.querySelector(".nav-btn.active")));

  try {
    const health = await fetch("/health").then((r) => r.json());
    el("server-name").textContent = health.server_name || "Auris";
    const status = await fetch("/api/auth/status", { credentials: "same-origin" }).then((r) => r.json());
    state.user = status.user || null;
    state.allowRegistration = status.allow_registration !== false;
    updateAuthUiVisibility();
    updateUserPill();

    if (status.user || state.token) {
      el("app-shell").classList.remove("locked");
      el("auth-overlay").classList.add("hidden");
      await refreshAll();
    } else {
      el("app-shell").classList.add("locked");
      el("btn-auth-close").classList.add("hidden");
      setAuthMode(!status.has_users && state.allowRegistration ? "register" : "login");
      el("auth-overlay").classList.remove("hidden");
    }
    setInterval(pollRemoteDevices, 2000);
    setInterval(pollLiveUpdates, 3000);
    setInterval(tickRemotePlayer, 1000);
  } catch (err) {
    toast(`Connection error: ${err.message}`);
  }
}

function isAdminUser() {
  return Boolean(state.token) || state.user?.role === "admin";
}

function updateAuthUiVisibility() {
  const regTab = el("tab-register");
  const tabsWrap = el("auth-mode-tabs");
  if (regTab && tabsWrap) {
    regTab.classList.toggle("hidden", !state.allowRegistration);
    tabsWrap.style.gridTemplateColumns = state.allowRegistration ? "1fr 1fr" : "1fr";
    const pill = el("auth-pill");
    if (pill) pill.style.display = state.allowRegistration ? "" : "none";
  }
  if (!state.allowRegistration && state.authMode === "register") {
    setAuthMode("login");
  }
}

function updateUserPill() {
  const pill = el("user-pill");
  if (state.user) {
    el("user-pill-name").textContent = `${state.user.username} (${state.user.role})`;
    pill.classList.remove("hidden");
  } else {
    pill.classList.add("hidden");
  }
  el("nav-manage")?.classList.toggle("hidden", !isAdminUser());
}

function setAuthMode(mode) {
  if (mode === "register" && !state.allowRegistration) mode = "login";
  state.authMode = mode;
  el("tab-login").classList.toggle("active", mode === "login");
  el("tab-register").classList.toggle("active", mode === "register");
  el("auth-mode-tabs")?.classList.toggle("is-second", mode === "register");
  el("auth-submit").textContent = mode === "login"
    ? (state.lang === "pt-BR" ? "Entrar" : "Sign in")
    : (state.lang === "pt-BR" ? "Criar conta" : "Create account");
}

let lastStatsSig = "";
let lastPlaylistsSig = "";
async function pollLiveUpdates() {
  if (el("app-shell")?.classList.contains("locked")) return;
  try {
    const [stats, sync, pls] = await Promise.all([
      apiFetch("/api/stats"),
      apiFetch("/api/sync/library").catch(() => null),
      apiFetch("/api/spotify/playlists").catch(() => null),
    ]);
    const sig = `${stats.track_count}|${stats.total_bytes}`;
    if (lastStatsSig && sig !== lastStatsSig) {
      el("server-stats").textContent = t().statsFmt(stats.track_count, fmtSize(stats.total_bytes) || "0 KB");
      await loadTracks();
      if (state.tab === "manage") renderAdminTracks();
    }
    lastStatsSig = sig;

    if (sync || pls) {
      const nextFavs = sync?.favorites || state.favorites;
      const nextHist = sync?.history || state.history || [];
      const nextSyncPls = sync?.playlists || state.syncedPlaylists;
      const nextPls = pls || state.playlists;
      const plSig = `${nextFavs.length}|${nextHist.length}:${nextHist[0]?.id || ""}|${nextSyncPls.map((p) => `${p.id}:${p.updated_at}`).join(",")}|${nextPls.map((p) => `${p.id}:${p.updated_at}`).join(",")}`;
      if (lastPlaylistsSig && plSig !== lastPlaylistsSig) {
        state.favorites = nextFavs;
        state.favoriteIds = new Set(nextFavs.map((f) => f.id));
        state.history = nextHist;
        state.syncedPlaylists = nextSyncPls;
        state.playlists = nextPls;
        updateCounts();
        renderPlaylists();
        if (state.tab === "favorites" || state.tab === "history") renderCurrentList();
        if (state.tab === "manage") renderAdminPlaylists();
      }
      lastPlaylistsSig = plSig;
    }
  } catch (_) {}
}

async function refreshAll() {
  await Promise.all([loadStats(), loadTracks(), loadSyncLibrary(), loadPlaylists(), pollRemoteDevices()]);
  if (isAdminUser()) loadAdminData().catch(() => {});
}

async function loadStats() {
  const stats = await apiFetch("/api/stats");
  el("server-stats").textContent = t().statsFmt(stats.track_count, fmtSize(stats.total_bytes) || "0 KB");
}

async function loadTracks() {
  const q = el("search-input").value.trim();
  state.allTracks = await apiFetch(`/api/tracks${q ? "?q=" + encodeURIComponent(q) : ""}`);
  updateCounts();
  renderCurrentList();
}

async function loadSyncLibrary() {
  try {
    const sync = await apiFetch("/api/sync/library");
    state.favorites = sync.favorites || [];
    state.favoriteIds = new Set(state.favorites.map((f) => f.id));
    state.history = sync.history || [];
    state.syncedPlaylists = sync.playlists || [];
    updateCounts();
    if (state.tab === "favorites" || state.tab === "history") renderCurrentList();
    if (state.tab === "spotify") renderPlaylists();
  } catch (_) {}
}

async function loadPlaylists() {
  state.playlists = await apiFetch("/api/spotify/playlists");
  renderPlaylists();
}

async function pollRemoteDevices() {
  try {
    const devs = await apiFetch("/api/remote/devices");
    state.devices = devs || [];
    renderDeviceOptions();
    syncRemotePlayerUI();
  } catch (_) {}
}

let remoteSnap = { deviceId: "", title: "", posMs: 0, durMs: 0, isPlaying: false, atMs: 0 };
let isSeekingRemote = false;
let isSlidingRemoteVol = false;

function syncRemotePlayerUI() {
  if (state.targetDevice === "pc") return;
  const dev = state.devices.find((d) => d.device_id === state.targetDevice);
  if (!dev) return;

  document.body.classList.add("has-player");
  el("player-bar").setAttribute("aria-hidden", "false");
  el("player-title").textContent = dev.title || "-";
  el("player-artist").textContent = dev.artist || dev.device_name || "-";
  const artBox = el("player-art-box");
  if (artBox && artBox.dataset.remoteArt !== (dev.artwork_uri || "")) {
    artBox.dataset.remoteArt = dev.artwork_uri || "";
    artBox.innerHTML = dev.artwork_uri ? `<img src="${dev.artwork_uri}" onerror="this.remove()" />` : SVG.music;
  }
  el("play-icon-svg").innerHTML = dev.is_playing
    ? '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>'
    : '<polygon points="8,5 19,12 8,19"/>';

  remoteSnap = {
    deviceId: dev.device_id,
    title: dev.title || "",
    posMs: Number(dev.position_ms || 0),
    durMs: Number(dev.duration_ms || 0),
    isPlaying: Boolean(dev.is_playing),
    atMs: Date.now(),
  };

  if (!isSeekingRemote) {
    el("time-cur").textContent = fmtTime(remoteSnap.posMs / 1000);
    el("time-dur").textContent = fmtTime(remoteSnap.durMs / 1000);
    el("seek-bar").value = remoteSnap.durMs > 0 ? (remoteSnap.posMs / remoteSnap.durMs) * 100 : 0;
    setRangeFill(el("seek-bar"));
  }
  if (!isSlidingRemoteVol && typeof dev.volume === "number" && dev.volume >= 0) {
    el("volume-bar").value = Math.max(0, Math.min(1, dev.volume));
    setRangeFill(el("volume-bar"));
  }
}

function tickRemotePlayer() {
  if (state.targetDevice === "pc" || !remoteSnap.isPlaying || isSeekingRemote || remoteSnap.durMs <= 0) return;
  const elapsed = Date.now() - remoteSnap.atMs;
  const estMs = Math.min(remoteSnap.durMs, remoteSnap.posMs + elapsed);
  el("time-cur").textContent = fmtTime(estMs / 1000);
  el("seek-bar").value = (estMs / remoteSnap.durMs) * 100;
  setRangeFill(el("seek-bar"));
}

function restorePcPlayerUI() {
  const track = state.queue[state.currentIndex];
  if (!track) {
    el("player-title").textContent = "-";
    el("player-artist").textContent = "-";
    el("player-art-box").innerHTML = SVG.music;
    el("time-cur").textContent = "0:00";
    el("time-dur").textContent = "0:00";
    el("seek-bar").value = 0;
    setRangeFill(el("seek-bar"));
  } else {
    el("player-title").textContent = track.title;
    el("player-artist").textContent = track.artist;
    const artUrl = track.artwork_uri || track.artworkUri || (track.file_name ? mediaUrl(`/api/tracks/${track.id}/cover`) : "");
    el("player-art-box").innerHTML = artUrl ? `<img src="${artUrl}" onerror="this.remove()" />` : SVG.music;
    el("time-cur").textContent = fmtTime(audio.currentTime);
    el("time-dur").textContent = fmtTime(audio.duration);
    el("seek-bar").value = audio.duration > 0 ? (audio.currentTime / audio.duration) * 100 : 0;
    setRangeFill(el("seek-bar"));
  }
  el("volume-bar").value = audio.volume;
  setRangeFill(el("volume-bar"));
  el("play-icon-svg").innerHTML = audio.paused
    ? '<polygon points="8,5 19,12 8,19"/>'
    : '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>';
}

function renderDeviceOptions() {
  const menu = el("device-menu");
  const label = el("device-picker-label");
  const icon = el("device-picker-icon");
  if (!menu || !label || !icon) return;

  const valid = state.targetDevice === "pc" || state.devices.some((d) => d.device_id === state.targetDevice);
  if (!valid) state.targetDevice = "pc";

  const activeDev = state.devices.find((d) => d.device_id === state.targetDevice);
  label.textContent = activeDev ? activeDev.device_name : t().thisPc;
  icon.innerHTML = activeDev ? SVG.phone : SVG.pc;

  menu.innerHTML = "";
  const items = [{ id: "pc", name: t().thisPc, isPc: true }, ...state.devices.map((d) => ({ id: d.device_id, name: d.device_name, isPc: false }))];
  items.forEach((item) => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = `device-option${state.targetDevice === item.id ? " active" : ""}`;
    btn.innerHTML = `${item.isPc ? SVG.pc : SVG.phone}<span></span>`;
    btn.querySelector("span").textContent = item.name;
    btn.onclick = () => {
      state.targetDevice = item.id;
      el("device-picker")?.classList.remove("open");
      el("device-picker-btn")?.setAttribute("aria-expanded", "false");
      renderDeviceOptions();
      if (state.targetDevice === "pc") {
        restorePcPlayerUI();
      } else {
        syncRemotePlayerUI();
      }
    };
    menu.appendChild(btn);
  });

  if (state.devices.length > 0) {
    document.body.classList.add("has-player");
    el("player-bar").setAttribute("aria-hidden", "false");
  }
}

function activeDisplayList() {
  if (state.tab === "catalog") return state.catalogTracks;
  if (state.tab === "favorites") return state.favorites;
  if (state.tab === "history") return state.history || [];
  if (state.tab === "all") return state.allTracks;
  return state.allTracks.filter((tr) => (tr.source || "upload").toLowerCase() === state.tab);
}

function renderCurrentList() {
  state.tracks = activeDisplayList();
  renderTracks();
}

function updateActiveTrackHighlight(scrollIntoView = false) {
  const container = el("track-list");
  if (!container) return;
  let ind = el("track-active-indicator");
  if (!ind) {
    ind = document.createElement("div");
    ind.id = "track-active-indicator";
    ind.className = "track-active-indicator";
    container.prepend(ind);
  }
  const currentId = state.queue[state.currentIndex]?.id;
  let activeRow = null;
  container.querySelectorAll(".track-row").forEach((r) => {
    const isMatch = Boolean(currentId) && r.dataset.trackId === currentId;
    r.classList.toggle("playing", isMatch);
    if (isMatch) activeRow = r;
  });
  if (activeRow) {
    ind.style.transform = `translateY(${activeRow.offsetTop}px)`;
    ind.style.height = `${activeRow.offsetHeight}px`;
    ind.style.opacity = "1";
    if (scrollIntoView) {
      activeRow.scrollIntoView({ behavior: "smooth", block: "nearest" });
    }
  } else {
    ind.style.opacity = "0";
  }
}

function renderTracks() {
  const container = el("track-list");
  container.innerHTML = "";
  if (!state.tracks.length) {
    const meta = t().tabs[state.tab] || t().tabs.all;
    container.innerHTML = `<div class="empty-state"><div class="empty-icon">${SVG.music}</div><h3>${meta.emptyTitle}</h3><p class="muted">${meta.emptyHint}</p></div>`;
    return;
  }

  const ind = document.createElement("div");
  ind.id = "track-active-indicator";
  ind.className = "track-active-indicator";
  container.appendChild(ind);

  const currentId = state.queue[state.currentIndex]?.id;
  state.tracks.forEach((track, idx) => {
    const row = document.createElement("div");
    row.className = `track-row${track.id === currentId ? " playing" : ""}`;
    row.dataset.trackId = track.id;
    row.onclick = () => playQueue(state.tracks, idx, idx >= state.currentIndex ? 1 : -1);

    const art = document.createElement("div");
    art.className = "track-art";
    const coverSrc = track.artwork_uri || track.artworkUri || (track.file_name ? mediaUrl(`/api/tracks/${track.id}/cover`) : "");
    if (coverSrc) {
      const img = document.createElement("img");
      img.src = coverSrc;
      img.onerror = () => {
        art.innerHTML = track.id === currentId ? SVG.wave : SVG.music;
      };
      art.appendChild(img);
    } else {
      art.innerHTML = track.id === currentId ? SVG.wave : SVG.music;
    }

    const meta = document.createElement("div");
    meta.className = "track-meta";
    const title = document.createElement("strong");
    title.textContent = track.title;
    const sub = document.createElement("div");
    sub.className = "track-sub";
    const artist = document.createElement("span");
    artist.textContent = track.artist;
    sub.append(artist);
    if (track.source) {
      const pill = document.createElement("span");
      pill.className = "pill";
      pill.textContent = track.source;
      sub.append(pill);
    }
    meta.append(title, sub);

    const actions = document.createElement("div");
    actions.className = "track-actions";

    const isFav = state.favoriteIds.has(track.id);
    const favBtn = document.createElement("button");
    favBtn.className = `icon-btn${isFav ? " active" : ""}`;
    favBtn.innerHTML = isFav ? SVG.heart : SVG.heartOutline;
    favBtn.onclick = async (e) => {
      e.stopPropagation();
      try {
        await apiFetch("/api/sync/favorites/toggle", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ track_id: track.id, track }),
        });
        await loadSyncLibrary();
        renderTracks();
      } catch (err) { toast(err.message); }
    };
    actions.append(favBtn);

    const shareBtn = document.createElement("button");
    shareBtn.className = "icon-btn";
    shareBtn.title = state.lang === "pt-BR" ? "Compartilhar" : "Share";
    shareBtn.innerHTML = SVG.share;
    shareBtn.onclick = async (e) => {
      e.stopPropagation();
      try {
        const res = await apiFetch("/api/share", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ server_track_id: track.file_name ? track.id : "", track }),
        });
        const fullUrl = `${window.location.origin}${res.url}`;
        await navigator.clipboard?.writeText(fullUrl).catch(() => {});
        toast(`${state.lang === "pt-BR" ? "Link público copiado" : "Public link copied"}: ${fullUrl}`);
      } catch (err) { toast(err.message); }
    };
    actions.append(shareBtn);

    if (track.file_name) {
      const dl = document.createElement("a");
      dl.className = "icon-btn";
      dl.innerHTML = SVG.download;
      dl.href = `${mediaUrl(`/api/tracks/${track.id}/stream`)}${state.token ? "&" : "?"}download=1`;
      dl.onclick = (e) => e.stopPropagation();

      const del = document.createElement("button");
      del.className = "icon-btn danger";
      del.innerHTML = SVG.trash;
      del.onclick = (e) => {
        e.stopPropagation();
        askConfirmDelete(track);
      };
      actions.append(dl, del);
    }

    row.append(art, meta, actions);
    container.appendChild(row);
  });
  requestAnimationFrame(() => updateActiveTrackHighlight(false));
}

function renderPlaylists() {
  const grid = el("playlists-grid");
  grid.innerHTML = "";
  const seen = new Set();
  const combined = [];
  (state.syncedPlaylists || []).forEach((pl) => {
    if (!seen.has(pl.id)) {
      seen.add(pl.id);
      combined.push({ ...pl, _synced: true });
    }
  });
  (state.playlists || []).forEach((pl) => {
    if (!seen.has(pl.id)) {
      seen.add(pl.id);
      combined.push(pl);
    }
  });
  if (!combined.length) {
    grid.innerHTML = `<p class="muted">${state.lang === "pt-BR" ? "Nenhuma playlist sincronizada ainda. Importe no app ou na aba Spotify e toque em Sincronizar no app." : "No synced playlists yet. Import one in the app or Spotify tab and tap Sync in the app."}</p>`;
    return;
  }
  combined.forEach((pl) => {
    const card = document.createElement("div");
    card.className = "pl-card";
    card.onclick = () => showPlaylistDetail(pl);
    if (pl.image_url) {
      const img = document.createElement("img");
      img.src = pl.image_url;
      card.appendChild(img);
    }
    const meta = document.createElement("div");
    meta.className = "meta";
    meta.innerHTML = `<strong>${pl.name}</strong><span class="muted">${(pl.tracks || []).length} track(s)</span>`;
    if (!pl._synced) {
      const syncBtn = document.createElement("button");
      syncBtn.className = "icon-btn";
      syncBtn.innerHTML = SVG.sync;
      syncBtn.onclick = async (e) => {
        e.stopPropagation();
        await apiFetch(`/api/spotify/playlists/${pl.id}/sync`, { method: "POST" });
        await loadPlaylists();
        toast("Synced!");
      };
      card.append(meta, syncBtn);
    } else {
      card.append(meta);
    }
    grid.appendChild(card);
  });
}

function ytThumbUrl(url) {
  if (!url) return "";
  const m = String(url).match(/(?:v=|youtu\.be\/)([A-Za-z0-9_-]{11})/);
  return m ? `https://i.ytimg.com/vi/${m[1]}/hqdefault.jpg` : "";
}

function showPlaylistDetail(pl) {
  const box = el("playlist-detail");
  box.classList.remove("hidden");
  box.innerHTML = `<div class="topbar"><strong>${pl.name} (${(pl.tracks || []).length})</strong><button class="btn-secondary" id="pl-close">Close</button></div>`;
  el("pl-close").onclick = () => box.classList.add("hidden");
  const list = pl.tracks || [];
  list.forEach((tr, idx) => {
    const row = document.createElement("div");
    row.className = "track-row";
    row.onclick = () => playQueue(list, idx, 1);

    const art = document.createElement("div");
    art.className = "track-art";
    const directThumb = tr.artwork_uri || tr.artworkUri || ytThumbUrl(tr.youtube_url) || "";
    const initialThumb = directThumb || pl.image_url || "";
    let imgEl = null;
    if (initialThumb) {
      imgEl = document.createElement("img");
      imgEl.src = initialThumb;
      imgEl.onerror = () => { art.innerHTML = SVG.music; };
      art.appendChild(imgEl);
    } else {
      art.innerHTML = SVG.music;
    }
    if (!directThumb && tr.title) {
      row.dataset.coverQuery = `${tr.artist || ""} ${tr.title}`.trim();
      row.__trackRef = tr;
    }

    const meta = document.createElement("div");
    meta.className = "track-meta";
    meta.innerHTML = `<strong></strong><span class="muted"></span>`;
    meta.querySelector("strong").textContent = tr.title;
    meta.querySelector("span").textContent = tr.artist;

    const saveBtn = document.createElement("button");
    saveBtn.className = "btn-secondary";
    saveBtn.textContent = state.lang === "pt-BR" ? "Salvar no servidor" : "Save to server";
    saveBtn.onclick = async (e) => {
      e.stopPropagation();
      saveBtn.disabled = true;
      try {
        await apiFetch("/api/youtube/download", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            url: tr.youtube_url || "",
            query: `${tr.artist} - ${tr.title} audio`,
            title: tr.title,
            artist: tr.artist,
            album: tr.album || pl.name,
            spotify_id: tr.spotify_id,
            source: "spotify",
            artwork_url: thumb,
          }),
        });
        toast(`Saved: ${tr.title}`);
        await Promise.all([loadStats(), loadTracks()]);
      } catch (err) { toast(err.message); } finally { saveBtn.disabled = false; }
    };
    row.append(art, meta, saveBtn);
    box.appendChild(row);
  });

  // Lazily resolve individual track covers for visible rows lacking a direct artwork_uri
  window.__coverCache = window.__coverCache || {};
  const observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (!entry.isIntersecting) return;
      const r = entry.target;
      observer.unobserve(r);
      const q = r.dataset.coverQuery;
      if (!q) return;
      const img = r.querySelector(".track-art img");
      if (!img) return;
      if (window.__coverCache[q]) {
        img.src = window.__coverCache[q];
        if (r.__trackRef) r.__trackRef.artwork_uri = window.__coverCache[q];
        return;
      }
      apiFetch(`/api/catalog/cover?q=${encodeURIComponent(q)}`)
        .then((res) => {
          if (res?.artwork_url) {
            window.__coverCache[q] = res.artwork_url;
            img.src = res.artwork_url;
            if (r.__trackRef) r.__trackRef.artwork_uri = res.artwork_url;
          }
        })
        .catch(() => {});
    });
  }, { rootMargin: "120px" });
  box.querySelectorAll(".track-row[data-cover-query]").forEach((r) => observer.observe(r));
}

async function playQueue(list, index, direction = 1) {
  if (!list.length) return;
  if (state.targetDevice !== "pc") {
    const dev = state.devices.find((d) => d.device_id === state.targetDevice);
    const payloadTracks = list.map((tr) => ({
      id: tr.id,
      title: tr.title,
      artist: tr.artist,
      album: tr.album || "",
      durationMs: tr.duration_ms || 0,
      artworkUri: tr.artwork_uri || tr.artworkUri || "",
      spotifyId: tr.spotify_id || "",
      serverTrackId: tr.file_name ? tr.id : "",
    }));
    try {
      await apiFetch("/api/remote/command", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ device_id: state.targetDevice, action: "play_queue", tracks: payloadTracks, start_index: index }),
      });
      toast(t().remoteSent(dev?.device_name || "Phone"));
    } catch (err) { toast(err.message); }
    return;
  }

  state.queue = [...list];
  state.currentIndex = Math.max(0, Math.min(index, state.queue.length - 1));
  const track = state.queue[state.currentIndex];
  audio.loop = false;
  document.body.classList.add("has-player");
  el("player-bar").setAttribute("aria-hidden", "false");
  const infoEl = document.querySelector(".player-info");
  if (infoEl) {
    infoEl.classList.remove("slide-next", "slide-prev");
    void infoEl.offsetWidth;
    infoEl.classList.add(direction < 0 ? "slide-prev" : "slide-next");
  }
  el("player-title").textContent = track.title;
  el("player-artist").textContent = track.artist;
  if (track.id) {
    apiFetch("/api/sync/history", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ track_id: track.id, track }),
    }).catch(() => {});
  }
  const cacheKey = `${track.artist || ""} ${track.title || ""}`.trim();
  const cachedArt = (window.__coverCache && window.__coverCache[cacheKey]) || "";
  const artUrl = track.artwork_uri || track.artworkUri || cachedArt || ytThumbUrl(track.youtube_url) || (track.file_name ? mediaUrl(`/api/tracks/${track.id}/cover`) : "");
  el("player-art-box").innerHTML = artUrl ? `<img src="${artUrl}" onerror="this.remove()" />` : SVG.music;
  if (!artUrl && cacheKey) {
    apiFetch(`/api/catalog/cover?q=${encodeURIComponent(cacheKey)}`)
      .then((res) => {
        if (res?.artwork_url && state.queue[state.currentIndex]?.id === track.id) {
          window.__coverCache = window.__coverCache || {};
          window.__coverCache[cacheKey] = res.artwork_url;
          el("player-art-box").innerHTML = `<img src="${res.artwork_url}" onerror="this.remove()" />`;
        }
      })
      .catch(() => {});
  }
  const canVideo = Boolean(track && track.title);
  el("btn-video-mode").classList.toggle("hidden", !canVideo);

  if (track.file_name) {
    audio.src = mediaUrl(`/api/tracks/${track.id}/stream`);
    audio.play().catch(() => {});
  } else {
    // Catalog track on PC -> resolve & cache on server then stream cleanly
    toast(`Loading ${track.title}...`);
    try {
      const saved = await apiFetch("/api/youtube/download", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          url: track.youtube_url || "",
          query: `${track.artist} - ${track.title} audio`,
          title: track.title,
          artist: track.artist,
          album: track.album || "",
          spotify_id: track.spotify_id || "",
          source: "spotify",
          artwork_url: track.artwork_uri || track.artworkUri || ytThumbUrl(track.youtube_url) || "",
        }),
      });
      state.queue[state.currentIndex] = saved;
      el("player-art-box").innerHTML = `<img src="${mediaUrl(`/api/tracks/${saved.id}/cover`)}" onerror="this.remove()" />`;
      audio.src = mediaUrl(`/api/tracks/${saved.id}/stream`);
      audio.play().catch(() => {});
      loadTracks().catch(() => {});
    } catch (err) { toast(err.message); }
  }
  updateActiveTrackHighlight(true);
  if (!el("video-overlay")?.classList.contains("hidden")) {
    openVideoForTrack(track);
  }
}

function nextTrack(auto = false) {
  if (state.targetDevice !== "pc") {
    apiFetch("/api/remote/command", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ device_id: state.targetDevice, action: "next" }) }).catch(() => {});
    return;
  }
  if (!state.queue.length) return;
  let next;
  if (state.shuffle && state.queue.length > 1) {
    do {
      next = Math.floor(Math.random() * state.queue.length);
    } while (next === state.currentIndex);
  } else {
    next = state.currentIndex + 1;
    if (next >= state.queue.length) {
      if (state.repeatMode === "all") {
        next = 0;
      } else if (auto) {
        audio.pause();
        audio.currentTime = 0;
        return;
      } else {
        return;
      }
    }
  }
  playQueue(state.queue, next, 1);
}

function prevTrack() {
  if (state.targetDevice !== "pc") {
    apiFetch("/api/remote/command", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ device_id: state.targetDevice, action: "previous" }) }).catch(() => {});
    return;
  }
  if (!state.queue.length) return;
  if (audio.currentTime > 4) { audio.currentTime = 0; return; }
  const prev = state.currentIndex > 0 ? state.currentIndex - 1 : 0;
  playQueue(state.queue, prev, -1);
}

function setRangeFill(inp) {
  if (!inp) return;
  const min = Number(inp.min || 0);
  const max = Number(inp.max || 100);
  const val = Number(inp.value || 0);
  const pct = max > min ? ((val - min) / (max - min)) * 100 : 0;
  inp.style.setProperty("--pct", `${Math.max(0, Math.min(100, pct))}%`);
}

audio.addEventListener("timeupdate", () => {
  if (state.targetDevice !== "pc") return;
  el("time-cur").textContent = fmtTime(audio.currentTime);
  el("time-dur").textContent = fmtTime(audio.duration);
  if (audio.duration > 0) {
    el("seek-bar").value = (audio.currentTime / audio.duration) * 100;
    setRangeFill(el("seek-bar"));
  }
});
audio.addEventListener("ended", () => {
  if (state.repeatMode === "one") {
    audio.currentTime = 0;
    audio.play().catch(() => {});
  } else {
    nextTrack(true);
  }
});
audio.addEventListener("play", () => {
  if (state.targetDevice === "pc") el("play-icon-svg").innerHTML = '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>';
  sendVideoCmd("playVideo");
});
audio.addEventListener("pause", () => {
  if (state.targetDevice === "pc") el("play-icon-svg").innerHTML = '<polygon points="8,5 19,12 8,19"/>';
  sendVideoCmd("pauseVideo");
});
audio.addEventListener("seeked", () => {
  sendVideoCmd("seekTo", [Math.floor(audio.currentTime || 0), true]);
});

el("btn-play").onclick = () => {
  if (state.targetDevice !== "pc") {
    apiFetch("/api/remote/command", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ device_id: state.targetDevice, action: "toggle_play" }) }).catch(() => {});
    return;
  }
  audio.paused ? audio.play() : audio.pause();
};
el("btn-next").onclick = () => nextTrack(false);
el("btn-prev").onclick = prevTrack;
el("btn-shuffle").onclick = () => { state.shuffle = !state.shuffle; el("btn-shuffle").classList.toggle("active", state.shuffle); };
el("btn-repeat").onclick = () => {
  const order = ["off", "all", "one"];
  state.repeatMode = order[(order.indexOf(state.repeatMode) + 1) % order.length];
  const btn = el("btn-repeat");
  btn.classList.toggle("active", state.repeatMode !== "off");
  btn.classList.toggle("repeat-one", state.repeatMode === "one");
};
el("seek-bar").oninput = () => {
  setRangeFill(el("seek-bar"));
  if (state.targetDevice !== "pc") {
    isSeekingRemote = true;
    if (remoteSnap.durMs > 0) {
      el("time-cur").textContent = fmtTime(((el("seek-bar").value / 100) * remoteSnap.durMs) / 1000);
    }
    return;
  }
  if (audio.duration > 0) audio.currentTime = (el("seek-bar").value / 100) * audio.duration;
};
el("seek-bar").onchange = () => {
  if (state.targetDevice !== "pc") {
    const posMs = remoteSnap.durMs > 0 ? Math.round((Number(el("seek-bar").value) / 100) * remoteSnap.durMs) : 0;
    remoteSnap.posMs = posMs;
    remoteSnap.atMs = Date.now();
    isSeekingRemote = false;
    apiFetch("/api/remote/command", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ device_id: state.targetDevice, action: "seek", position_ms: posMs }),
    }).catch(() => {});
  }
};
el("volume-bar").oninput = () => {
  setRangeFill(el("volume-bar"));
  if (state.targetDevice !== "pc") {
    isSlidingRemoteVol = true;
    return;
  }
  audio.volume = Number(el("volume-bar").value);
};
el("volume-bar").onchange = () => {
  if (state.targetDevice !== "pc") {
    isSlidingRemoteVol = false;
    const vol = Number(el("volume-bar").value);
    apiFetch("/api/remote/command", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ device_id: state.targetDevice, action: "set_volume", volume: vol }),
    }).catch(() => {});
  }
};
setRangeFill(el("seek-bar"));
setRangeFill(el("volume-bar"));
el("device-picker-btn").onclick = (e) => {
  e.stopPropagation();
  const picker = el("device-picker");
  const open = !picker.classList.contains("open");
  picker.classList.toggle("open", open);
  el("device-picker-btn").setAttribute("aria-expanded", String(open));
};
document.addEventListener("click", (e) => {
  const picker = el("device-picker");
  if (picker && !picker.contains(e.target)) {
    picker.classList.remove("open");
    el("device-picker-btn")?.setAttribute("aria-expanded", "false");
  }
});

el("btn-play-all").onclick = () => { if (state.tracks.length) playQueue(state.tracks, 0); };
el("btn-shuffle-all").onclick = () => { if (state.tracks.length) playQueue([...state.tracks].sort(() => Math.random() - 0.5), 0); };

function switchTab(btn) {
  const newTab = btn.dataset.tab;
  if (newTab === state.tab) return;
  const tabs = t().tabs;
  const oldIndex = tabs[state.tab]?.index ?? 0;
  const newIndex = tabs[newTab]?.index ?? 0;

  document.querySelectorAll(".nav-btn").forEach((b) => b.classList.remove("active"));
  btn.classList.add("active");
  moveNavIndicator(btn);

  state.tab = newTab;
  const meta = tabs[newTab] || tabs.all;
  el("view-title").textContent = meta.title;
  el("view-subtitle").textContent = meta.subtitle;

  el("panel-catalog").classList.toggle("hidden", newTab !== "catalog");
  el("panel-playlists").classList.toggle("hidden", newTab !== "playlists");
  el("panel-youtube").classList.toggle("hidden", newTab !== "youtube");
  el("panel-spotify").classList.toggle("hidden", newTab !== "spotify");
  el("panel-upload").classList.toggle("hidden", newTab !== "upload");
  el("panel-manage").classList.toggle("hidden", newTab !== "manage");
  el("track-list").classList.toggle("hidden", newTab === "manage" || newTab === "playlists");

  const stage = el("view-stage");
  stage.classList.remove("enter-down", "enter-up");
  void stage.offsetWidth;
  stage.classList.add(newIndex >= oldIndex ? "enter-down" : "enter-up");

  if (newTab === "manage") {
    loadAdminData().catch(() => {});
  } else if (newTab === "playlists") {
    renderPlaylists();
  } else {
    renderCurrentList();
  }
}

document.querySelectorAll(".nav-btn").forEach((b) => (b.onclick = () => switchTab(b)));
el("search-input").oninput = () => { clearTimeout(window.__searchTimer); window.__searchTimer = setTimeout(() => loadTracks().catch(() => {}), 180); };
el("btn-search-toggle").onmousedown = (e) => e.preventDefault();
el("btn-search-toggle").onclick = () => {
  const wrap = el("search-wrap");
  const inp = el("search-input");
  const willOpen = !wrap.classList.contains("expanded");
  wrap.classList.toggle("expanded", willOpen);
  if (willOpen) {
    inp.focus();
  } else {
    inp.blur();
    if (inp.value.trim()) {
      inp.value = "";
      loadTracks().catch(() => {});
    }
  }
};
document.addEventListener("click", (e) => {
  const wrap = el("search-wrap");
  const inp = el("search-input");
  if (wrap && wrap.classList.contains("expanded") && !wrap.contains(e.target) && !inp.value.trim()) {
    wrap.classList.remove("expanded");
  }
});
el("search-input").onkeydown = (e) => {
  if (e.key === "Escape") {
    const inp = el("search-input");
    inp.value = "";
    el("search-wrap").classList.remove("expanded");
    inp.blur();
    loadTracks().catch(() => {});
  }
};

// Catalog Discover
async function runCatalogSearch() {
  const q = el("catalog-input").value.trim();
  if (!q) return;
  try {
    const res = await apiFetch(`/api/catalog/search?q=${encodeURIComponent(q)}`);
    state.catalogArtists = res.artists || [];
    state.catalogAlbums = res.albums || [];
    state.catalogTracks = res.tracks || [];
    el("catalog-detail-bar").classList.add("hidden");
    renderCatalogStrips();
    renderCurrentList();
  } catch (err) { toast(err.message); }
}

function renderCatalogStrips() {
  const artBox = el("catalog-artists");
  const albBox = el("catalog-albums");
  artBox.innerHTML = "";
  albBox.innerHTML = "";
  artBox.classList.toggle("hidden", !state.catalogArtists.length);
  albBox.classList.toggle("hidden", !state.catalogAlbums.length);

  state.catalogArtists.forEach((a) => {
    const c = document.createElement("div");
    c.className = "cat-card artist";
    c.innerHTML = `<img src="${a.picture_url || '/icon.png'}" /><strong>${a.name}</strong>`;
    c.onclick = async () => {
      state.catalogTracks = await apiFetch(`/api/catalog/artist/${a.id}`);
      el("catalog-detail-title").textContent = a.name;
      el("catalog-detail-bar").classList.remove("hidden");
      artBox.classList.add("hidden");
      albBox.classList.add("hidden");
      renderCurrentList();
    };
    artBox.appendChild(c);
  });

  state.catalogAlbums.forEach((al) => {
    const c = document.createElement("div");
    c.className = "cat-card";
    c.innerHTML = `<img src="${al.cover_url || '/icon.png'}" /><strong>${al.title}</strong><span class="muted">${al.artist}</span>`;
    c.onclick = async () => {
      state.catalogTracks = await apiFetch(`/api/catalog/album/${al.id}`);
      el("catalog-detail-title").textContent = al.title;
      el("catalog-detail-bar").classList.remove("hidden");
      artBox.classList.add("hidden");
      albBox.classList.add("hidden");
      renderCurrentList();
    };
    albBox.appendChild(c);
  });
}

el("btn-catalog-search").onclick = runCatalogSearch;
el("catalog-input").onkeydown = (e) => { if (e.key === "Enter") runCatalogSearch(); };
el("btn-catalog-back").onclick = () => { el("catalog-detail-bar").classList.add("hidden"); runCatalogSearch(); };

el("btn-scan").onclick = async () => {
  const btn = el("btn-scan");
  btn.classList.add("spinning");
  try {
    const res = await apiFetch("/api/scan", { method: "POST" });
    toast(`Scan: +${res.added} / -${res.removed} (${res.total} total)`);
    await Promise.all([loadStats(), loadTracks()]);
  } catch (err) { toast(err.message); } finally { btn.classList.remove("spinning"); }
};

el("btn-yt-download").onclick = async () => {
  const url = el("yt-url-input").value.trim();
  if (!url) return;
  el("btn-yt-download").disabled = true;
  try {
    const tr = await apiFetch("/api/youtube/download", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ url, source: "youtube" }) });
    el("yt-url-input").value = "";
    toast(`Saved: ${tr.title}`);
    await Promise.all([loadStats(), loadTracks()]);
  } catch (err) { toast(err.message); } finally { el("btn-yt-download").disabled = false; }
};

el("btn-sp-import").onclick = async () => {
  const url = el("sp-url-input").value.trim();
  if (!url) return;
  el("btn-sp-import").disabled = true;
  try {
    const pl = await apiFetch("/api/spotify/playlists/import", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ url }) });
    el("sp-url-input").value = "";
    await loadPlaylists();
    showPlaylistDetail(pl);
  } catch (err) { toast(err.message); } finally { el("btn-sp-import").disabled = false; }
};

el("btn-import-file").onclick = () => el("pl-file-input").click();
el("pl-file-input").onchange = async (e) => {
  const file = e.target.files?.[0];
  e.target.value = "";
  if (!file) return;
  el("btn-import-file").disabled = true;
  try {
    const fd = new FormData();
    fd.append("file", file);
    const res = await apiFetch("/api/sync/playlists/import-file", { method: "POST", body: fd });
    await loadSyncLibrary();
    toast(`Importada: ${res.name} (${res.track_count} faixas)`);
  } catch (err) {
    toast(err.message);
  } finally {
    el("btn-import-file").disabled = false;
  }
};

function setSelectedFiles(fileList) {
  state.selectedFiles = Array.from(fileList || []);
  const box = el("selected-files");
  const actions = el("upload-actions");
  box.innerHTML = "";
  box.classList.toggle("hidden", !state.selectedFiles.length);
  actions.classList.toggle("hidden", !state.selectedFiles.length);
  state.selectedFiles.forEach((f) => {
    const chip = document.createElement("div");
    chip.className = "file-chip";
    chip.innerHTML = `<span>${f.name}</span><span class="size">${fmtSize(f.size)}</span>`;
    box.appendChild(chip);
  });
}

const dropzone = el("dropzone");
const uploadInput = el("upload-file-input");
uploadInput.addEventListener("change", () => setSelectedFiles(uploadInput.files));
dropzone.addEventListener("dragover", (e) => { e.preventDefault(); dropzone.classList.add("dragover"); });
dropzone.addEventListener("dragleave", () => dropzone.classList.remove("dragover"));
dropzone.addEventListener("drop", (e) => { e.preventDefault(); dropzone.classList.remove("dragover"); if (e.dataTransfer?.files?.length) setSelectedFiles(e.dataTransfer.files); });
el("btn-upload-clear").onclick = () => { uploadInput.value = ""; setSelectedFiles([]); };
el("btn-upload-send").onclick = async () => {
  if (!state.selectedFiles.length) return;
  el("btn-upload-send").disabled = true;
  try {
    for (const f of state.selectedFiles) {
      const fd = new FormData();
      fd.append("file", f);
      fd.append("source", "upload");
      await apiFetch("/api/tracks/upload", { method: "POST", body: fd });
    }
    uploadInput.value = "";
    setSelectedFiles([]);
    toast("Upload complete!");
    await Promise.all([loadStats(), loadTracks()]);
  } catch (err) { toast(err.message); } finally { el("btn-upload-send").disabled = false; }
};

el("tab-login").onclick = () => setAuthMode("login");
el("tab-register").onclick = () => setAuthMode("register");
el("auth-submit").onclick = async () => {
  const username = el("auth-username").value.trim();
  const password = el("auth-password").value;
  try {
    const endpoint = state.authMode === "register" ? "/api/auth/register" : "/api/auth/login";
    const res = await fetch(endpoint, {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ username, password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.detail || `HTTP ${res.status}`);
    state.user = data.user;
    updateUserPill();
    el("token-error").classList.add("hidden");
    el("app-shell").classList.remove("locked");
    el("auth-overlay").classList.add("hidden");
    await refreshAll();
  } catch (err) {
    el("token-error").textContent = err.message;
    el("token-error").classList.remove("hidden");
  }
};

let pendingConfirmAction = null;
function askConfirm(title, body, onConfirm) {
  pendingConfirmAction = onConfirm;
  el("confirm-title").textContent = title;
  el("confirm-body").textContent = body;
  el("confirm-overlay").classList.remove("hidden");
}
function askConfirmDelete(track) {
  askConfirm(
    state.lang === "pt-BR" ? "Excluir música?" : "Delete track?",
    track.title,
    async () => {
      await apiFetch(`/api/tracks/${track.id}`, { method: "DELETE" });
      await Promise.all([loadStats(), loadTracks()]);
      if (state.tab === "manage") renderAdminTracks();
      toast(state.lang === "pt-BR" ? "Música removida" : "Track deleted");
    }
  );
}
el("confirm-cancel").onclick = () => {
  pendingConfirmAction = null;
  el("confirm-overlay").classList.add("hidden");
};
el("confirm-overlay").onclick = (e) => {
  if (e.target === el("confirm-overlay")) {
    pendingConfirmAction = null;
    el("confirm-overlay").classList.add("hidden");
  }
};
el("confirm-ok").onclick = async () => {
  const fn = pendingConfirmAction;
  pendingConfirmAction = null;
  el("confirm-overlay").classList.add("hidden");
  if (!fn) return;
  try {
    await fn();
  } catch (err) { toast(err.message); }
};

let editingTrackId = null;
function openEditTrack(track) {
  editingTrackId = track.id;
  el("edit-track-title").value = track.title || "";
  el("edit-track-artist").value = track.artist || "";
  el("edit-track-album").value = track.album || "";
  el("edit-track-overlay").classList.remove("hidden");
}
function closeEditTrack() {
  editingTrackId = null;
  el("edit-track-overlay").classList.add("hidden");
}
el("btn-edit-close").onclick = closeEditTrack;
el("edit-track-cancel").onclick = closeEditTrack;
el("edit-track-overlay").onclick = (e) => { if (e.target === el("edit-track-overlay")) closeEditTrack(); };
el("edit-track-save").onclick = async () => {
  if (!editingTrackId) return;
  try {
    await apiFetch(`/api/tracks/${editingTrackId}`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        title: el("edit-track-title").value.trim(),
        artist: el("edit-track-artist").value.trim(),
        album: el("edit-track-album").value.trim(),
      }),
    });
    closeEditTrack();
    await loadTracks();
    renderAdminTracks();
    toast(state.lang === "pt-BR" ? "Faixa atualizada" : "Track updated");
  } catch (err) { toast(err.message); }
};

async function loadAdminData() {
  if (!isAdminUser()) return;
  const [settings, users] = await Promise.all([
    apiFetch("/api/admin/settings"),
    apiFetch("/api/admin/users"),
  ]);
  state.allowRegistration = settings.allow_registration !== false;
  updateAuthUiVisibility();
  const regCheckbox = el("setting-allow-reg");
  if (regCheckbox) regCheckbox.checked = state.allowRegistration;
  state.adminUsers = users || [];
  renderAdminUsers();
  renderAdminTracks();
  renderAdminPlaylists();
}

function renderAdminUsers() {
  const box = el("admin-users-list");
  if (!box) return;
  box.innerHTML = "";
  state.adminUsers.forEach((u) => {
    const row = document.createElement("div");
    row.className = "manage-row";
    const meta = document.createElement("div");
    meta.className = "manage-meta";
    meta.innerHTML = `<strong>${u.username}</strong><span>${(u.created_at || "").slice(0, 10)}</span>`;

    const actions = document.createElement("div");
    actions.className = "manage-actions";
    const badge = document.createElement("span");
    badge.className = `role-badge${u.role === "admin" ? " admin" : ""}`;
    badge.textContent = u.role;

    const toggleRole = document.createElement("button");
    toggleRole.className = "btn-secondary";
    toggleRole.textContent = u.role === "admin" ? "User" : "Admin";
    toggleRole.onclick = async () => {
      const nextRole = u.role === "admin" ? "user" : "admin";
      try {
        await apiFetch(`/api/admin/users/${u.id}`, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ role: nextRole }),
        });
        await loadAdminData();
      } catch (err) { toast(err.message); }
    };

    const del = document.createElement("button");
    del.className = "icon-btn danger";
    del.innerHTML = SVG.trash;
    del.onclick = () => {
      askConfirm(
        state.lang === "pt-BR" ? "Remover usuário?" : "Remove user?",
        u.username,
        async () => {
          await apiFetch(`/api/admin/users/${u.id}`, { method: "DELETE" });
          await loadAdminData();
          toast(state.lang === "pt-BR" ? "Usuário removido" : "User removed");
        }
      );
    };
    actions.append(badge, toggleRole);
    if (!state.user || state.user.id !== u.id) actions.append(del);
    row.append(meta, actions);
    box.appendChild(row);
  });
}

function renderAdminTracks() {
  const box = el("admin-tracks-list");
  if (!box) return;
  box.innerHTML = "";
  const list = state.manageSource === "all"
    ? state.allTracks
    : state.allTracks.filter((tr) => (tr.source || "upload").toLowerCase() === state.manageSource);
  if (!list.length) {
    box.innerHTML = `<p class="muted">${state.lang === "pt-BR" ? "Nenhuma faixa encontrada." : "No tracks found."}</p>`;
    return;
  }
  list.forEach((tr) => {
    const row = document.createElement("div");
    row.className = "manage-row";
    const meta = document.createElement("div");
    meta.className = "manage-meta";
    meta.innerHTML = `<strong>${tr.title}</strong><span>${tr.artist} • ${tr.source || "upload"} • ${fmtSize(tr.file_size)}</span>`;
    const actions = document.createElement("div");
    actions.className = "manage-actions";
    const editBtn = document.createElement("button");
    editBtn.className = "icon-btn";
    editBtn.innerHTML = SVG.edit;
    editBtn.onclick = () => openEditTrack(tr);
    const delBtn = document.createElement("button");
    delBtn.className = "icon-btn danger";
    delBtn.innerHTML = SVG.trash;
    delBtn.onclick = () => askConfirmDelete(tr);
    actions.append(editBtn, delBtn);
    row.append(meta, actions);
    box.appendChild(row);
  });
}

function renderAdminPlaylists() {
  const box = el("admin-playlists-list");
  if (!box) return;
  box.innerHTML = "";
  const items = [
    ...(state.playlists || []).map((p) => ({ ...p, _type: "server" })),
    ...(state.syncedPlaylists || []).map((p) => ({ ...p, _type: "sync" })),
  ];
  if (!items.length) {
    box.innerHTML = `<p class="muted">${state.lang === "pt-BR" ? "Nenhuma playlist salva." : "No playlists saved."}</p>`;
    return;
  }
  items.forEach((pl) => {
    const row = document.createElement("div");
    row.className = "manage-row";
    const meta = document.createElement("div");
    meta.className = "manage-meta";
    meta.innerHTML = `<strong>${pl.name}</strong><span>${(pl.tracks || []).length} track(s) • ${pl._type}</span>`;
    const actions = document.createElement("div");
    actions.className = "manage-actions";
    const delBtn = document.createElement("button");
    delBtn.className = "icon-btn danger";
    delBtn.innerHTML = SVG.trash;
    delBtn.onclick = () => {
      askConfirm(
        state.lang === "pt-BR" ? "Excluir playlist?" : "Delete playlist?",
        pl.name,
        async () => {
          const endpoint = pl._type === "sync" ? `/api/sync/playlists/${pl.id}` : `/api/spotify/playlists/${pl.id}`;
          await apiFetch(endpoint, { method: "DELETE" });
          await Promise.all([loadPlaylists(), loadSyncLibrary()]);
          renderAdminPlaylists();
          toast(state.lang === "pt-BR" ? "Playlist removida" : "Playlist deleted");
        }
      );
    };
    actions.append(delBtn);
    row.append(meta, actions);
    box.appendChild(row);
  });
}

el("setting-allow-reg")?.addEventListener("change", async (e) => {
  const allow = e.target.checked;
  try {
    const res = await apiFetch("/api/admin/settings", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ allow_registration: allow }),
    });
    state.allowRegistration = res.allow_registration !== false;
    updateAuthUiVisibility();
    toast(state.lang === "pt-BR" ? "Configuração salva" : "Settings saved");
  } catch (err) {
    e.target.checked = !allow;
    toast(err.message);
  }
});

document.querySelectorAll("#admin-role-switch button").forEach((btn) => {
  btn.onclick = () => {
    state.adminNewRole = btn.dataset.role;
    document.querySelectorAll("#admin-role-switch button").forEach((b) => b.classList.toggle("active", b === btn));
    el("admin-role-switch")?.classList.toggle("is-second", state.adminNewRole === "admin");
  };
});

el("btn-admin-create-user")?.addEventListener("click", async () => {
  const username = el("admin-new-user").value.trim();
  const password = el("admin-new-pass").value;
  try {
    await apiFetch("/api/admin/users", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ username, password, role: state.adminNewRole }),
    });
    el("admin-new-user").value = "";
    el("admin-new-pass").value = "";
    await loadAdminData();
    toast(state.lang === "pt-BR" ? "Usuário criado" : "User created");
  } catch (err) { toast(err.message); }
});

document.querySelectorAll("#manage-source-chips .chip").forEach((chip) => {
  chip.onclick = () => {
    state.manageSource = chip.dataset.src;
    document.querySelectorAll("#manage-source-chips .chip").forEach((c) => c.classList.toggle("active", c === chip));
    renderAdminTracks();
  };
});

el("token-toggle").onclick = () => {
  document.querySelector(".token-fallback")?.classList.toggle("open");
};

function sendVideoCmd(func, args = []) {
  const frame = el("video-iframe");
  if (!frame || !frame.contentWindow || el("video-overlay")?.classList.contains("hidden")) return;
  frame.contentWindow.postMessage(JSON.stringify({ event: "command", func, args }), "*");
}

function extractYtId(url) {
  if (!url) return "";
  const m = String(url).match(/(?:v=|youtu\.be\/)([A-Za-z0-9_-]{11})/);
  return m ? m[1] : "";
}

async function openVideoForTrack(track) {
  if (!track) return;
  const overlay = el("video-overlay");
  const frame = el("video-iframe");
  el("video-title").textContent = track.title;
  overlay.classList.remove("hidden");

  try {
    window.__videoIdCache = window.__videoIdCache || {};
    const q = `${track.artist || ""} ${track.title || ""}`.trim();
    let vid = extractYtId(track.youtube_url) || window.__videoIdCache[q] || "";
    if (!vid) {
      const res = await apiFetch(`/api/youtube/video-id?q=${encodeURIComponent(q)}&url=${encodeURIComponent(track.youtube_url || "")}`);
      vid = res.video_id || "";
      if (vid) window.__videoIdCache[q] = vid;
    }
    if (!vid) throw new Error(state.lang === "pt-BR" ? "Vídeo indisponível" : "Video unavailable");
    const startSec = Math.floor(audio.currentTime || 0);
    const autoPlay = audio.paused ? 0 : 1;
    frame.src = `https://www.youtube-nocookie.com/embed/${vid}?autoplay=${autoPlay}&mute=1&start=${startSec}&controls=0&modestbranding=1&rel=0&playsinline=1&enablejsapi=1`;
  } catch (err) {
    closeVideoModal();
    toast(err.message);
  }
}

el("btn-video-mode").onclick = async () => {
  const track = state.queue[state.currentIndex];
  if (!track) return;
  const overlay = el("video-overlay");
  if (!overlay.classList.contains("hidden")) {
    closeVideoModal();
    return;
  }
  await openVideoForTrack(track);
};

function closeVideoModal() {
  const frame = el("video-iframe");
  if (frame) frame.removeAttribute("src");
  el("video-overlay").classList.add("hidden");
}
el("btn-video-close").onclick = closeVideoModal;

el("btn-open-auth").onclick = () => {
  setAuthMode(state.allowRegistration ? "register" : "login");
  el("btn-auth-close").classList.remove("hidden");
  el("auth-overlay").classList.remove("hidden");
};
el("btn-auth-close").onclick = () => {
  if (!el("app-shell").classList.contains("locked")) {
    el("auth-overlay").classList.add("hidden");
  }
};
el("btn-logout").onclick = async () => {
  await fetch("/api/auth/logout", { method: "POST", credentials: "same-origin" });
  state.user = null;
  state.token = "";
  localStorage.removeItem("auris_token");
  updateUserPill();
  el("app-shell").classList.add("locked");
  el("btn-auth-close").classList.add("hidden");
  el("auth-overlay").classList.remove("hidden");
};

el("token-submit").onclick = async () => {
  state.token = el("token-input").value.trim();
  try {
    await apiFetch("/api/ping");
    localStorage.setItem("auris_token", state.token);
    updateUserPill();
    el("token-error").classList.add("hidden");
    el("app-shell").classList.remove("locked");
    el("auth-overlay").classList.add("hidden");
    await refreshAll();
  } catch (err) {
    el("token-error").textContent = err.message;
    el("token-error").classList.remove("hidden");
  }
};

boot();
