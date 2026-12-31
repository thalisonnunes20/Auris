package api

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/csv"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"html"
	"io"
	"mime"
	"mime/multipart"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/dhowden/tag"
	"github.com/thalisonnunes20/auris/server/internal/catalog"
	"github.com/thalisonnunes20/auris/server/internal/config"
	"github.com/thalisonnunes20/auris/server/internal/db"
	"github.com/thalisonnunes20/auris/server/internal/remote"
	"github.com/thalisonnunes20/auris/server/internal/scanner"
	"github.com/thalisonnunes20/auris/server/internal/spotify"
	"github.com/thalisonnunes20/auris/server/internal/youtube"
	"golang.org/x/crypto/bcrypt"
)

const (
	maxCoverBytes      int64 = 10 * 1024 * 1024
	uploadFormHeadroom int64 = 12 * 1024 * 1024
)

var allowedAudioExtensions = scanner.SupportedAudioExtensions

var allowedCoverExtensions = map[string]string{
	".jpg":  "image/jpeg",
	".jpeg": "image/jpeg",
	".png":  "image/png",
	".webp": "image/webp",
}

type ctxKey string

const (
	ctxUserKey      ctxKey = "auris_user"
	ctxTokenAuthKey ctxKey = "auris_token_auth"
	sessionCookie          = "auris_session"
)

type Handler struct {
	cfg          config.Config
	store        *db.Store
	hub          *remote.Hub
	limiter      *authRateLimiter
	mux          *http.ServeMux
	coverMu      sync.RWMutex
	coverCache   map[string]string
	videoIDCache map[string]string
}

func NewHandler(cfg config.Config, store *db.Store) http.Handler {
	h := &Handler{
		cfg:          cfg,
		store:        store,
		hub:          remote.NewHub(),
		limiter:      newAuthRateLimiter(),
		mux:          http.NewServeMux(),
		coverCache:   make(map[string]string),
		videoIDCache: make(map[string]string),
	}

	h.mux.HandleFunc("GET /health", h.handleHealth)
	h.mux.HandleFunc("GET /api/auth/status", h.handleAuthStatus)
	h.mux.HandleFunc("POST /api/auth/register", h.handleRegister)
	h.mux.HandleFunc("POST /api/auth/login", h.handleLogin)
	h.mux.HandleFunc("POST /api/auth/logout", h.handleLogout)

	h.mux.HandleFunc("GET /api/ping", h.requireAuth(h.handlePing, false))
	h.mux.HandleFunc("GET /api/stats", h.requireAuth(h.handleStats, false))
	h.mux.HandleFunc("POST /api/scan", h.requireAuth(h.handleScanLibrary, false))

	h.mux.HandleFunc("GET /api/tracks", h.requireAuth(h.handleListTracks, false))
	h.mux.HandleFunc("GET /api/tracks/{id}/stream", h.requireAuth(h.handleStreamTrack, true))
	h.mux.HandleFunc("GET /api/tracks/{id}/cover", h.requireAuth(h.handleGetCover, true))
	h.mux.HandleFunc("POST /api/tracks/upload", h.requireAuth(h.handleUploadTrack, false))
	h.mux.HandleFunc("PATCH /api/tracks/{id}", h.requireAuth(h.handleUpdateTrack, false))
	h.mux.HandleFunc("DELETE /api/tracks/{id}", h.requireAuth(h.handleDeleteTrack, false))

	h.mux.HandleFunc("POST /api/youtube/download", h.requireAuth(h.handleYouTubeDownload, false))
	h.mux.HandleFunc("POST /api/youtube/resolve", h.requireAuth(h.handleYouTubeResolve, false))
	h.mux.HandleFunc("GET /api/youtube/video-id", h.requireAuth(h.handleYouTubeVideoID, false))
	h.mux.HandleFunc("GET /api/youtube/video-proxy", h.requireAuth(h.handleYouTubeVideoProxy, true))
	h.mux.HandleFunc("GET /api/youtube/search", h.requireAuth(h.handleYouTubeSearch, false))

	h.mux.HandleFunc("GET /api/spotify/playlists", h.requireAuth(h.handleListPlaylists, false))
	h.mux.HandleFunc("POST /api/spotify/playlists/import", h.requireAuth(h.handleImportPlaylist, false))
	h.mux.HandleFunc("POST /api/spotify/playlists/{id}/sync", h.requireAuth(h.handleSyncPlaylist, false))
	h.mux.HandleFunc("DELETE /api/spotify/playlists/{id}", h.requireAuth(h.handleDeletePlaylist, false))

	h.mux.HandleFunc("GET /api/catalog/search", h.requireAuth(h.handleCatalogSearch, false))
	h.mux.HandleFunc("GET /api/catalog/cover", h.requireAuth(h.handleCatalogCover, false))
	h.mux.HandleFunc("GET /api/catalog/album/{id}", h.requireAuth(h.handleCatalogAlbum, false))
	h.mux.HandleFunc("GET /api/catalog/artist/{id}", h.requireAuth(h.handleCatalogArtist, false))

	h.mux.HandleFunc("GET /api/sync/library", h.requireAuth(h.handleSyncLibrary, false))
	h.mux.HandleFunc("POST /api/sync/favorites/toggle", h.requireAuth(h.handleSyncToggleFavorite, false))
	h.mux.HandleFunc("POST /api/sync/history", h.requireAuth(h.handleSyncRecordHistory, false))
	h.mux.HandleFunc("POST /api/sync/playlists", h.requireAuth(h.handleSyncUpsertPlaylist, false))
	h.mux.HandleFunc("DELETE /api/sync/playlists/{id}", h.requireAuth(h.handleSyncDeletePlaylist, false))
	h.mux.HandleFunc("POST /api/sync/playlists/import-file", h.requireAuth(h.handleSyncImportPlaylistFile, false))

	h.mux.HandleFunc("POST /api/share", h.requireAuth(h.handleCreateShare, false))
	h.mux.HandleFunc("GET /s/{id}", h.handlePublicSharePage)
	h.mux.HandleFunc("GET /api/share/{id}/stream", h.handlePublicShareStream)
	h.mux.HandleFunc("GET /api/share/{id}/cover", h.handlePublicShareCover)

	h.mux.HandleFunc("GET /api/admin/settings", h.requireAdmin(h.handleAdminGetSettings))
	h.mux.HandleFunc("POST /api/admin/settings", h.requireAdmin(h.handleAdminUpdateSettings))
	h.mux.HandleFunc("GET /api/admin/users", h.requireAdmin(h.handleAdminListUsers))
	h.mux.HandleFunc("POST /api/admin/users", h.requireAdmin(h.handleAdminCreateUser))
	h.mux.HandleFunc("PATCH /api/admin/users/{id}", h.requireAdmin(h.handleAdminUpdateUser))
	h.mux.HandleFunc("DELETE /api/admin/users/{id}", h.requireAdmin(h.handleAdminDeleteUser))

	h.mux.HandleFunc("POST /api/remote/heartbeat", h.requireAuth(h.handleRemoteHeartbeat, false))
	h.mux.HandleFunc("GET /api/remote/devices", h.requireAuth(h.handleRemoteDevices, false))
	h.mux.HandleFunc("POST /api/remote/command", h.requireAuth(h.handleRemoteCommand, false))

	return h.withCORS(h.mux)
}

func (h *Handler) withCORS(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Referrer-Policy", "no-referrer")

		origin := strings.TrimSpace(r.Header.Get("Origin"))
		if origin != "" && h.isAllowedOrigin(origin) {
			w.Header().Set("Access-Control-Allow-Origin", origin)
			w.Header().Set("Access-Control-Allow-Credentials", "true")
			w.Header().Add("Vary", "Origin")
		} else if h.cfg.WebDomain == "" && h.cfg.APIDomain == "" {
			w.Header().Set("Access-Control-Allow-Origin", "*")
		}
		w.Header().Set("Access-Control-Allow-Methods", "GET, POST, PATCH, DELETE, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Authorization, X-API-Key, X-Session-Token, Content-Type")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}

func (h *Handler) isAllowedOrigin(origin string) bool {
	if h.cfg.WebDomain == "" && h.cfg.APIDomain == "" {
		return true
	}
	lower := strings.ToLower(strings.TrimRight(origin, "/"))
	for _, dom := range []string{h.cfg.WebDomain, h.cfg.APIDomain} {
		d := strings.ToLower(strings.TrimRight(strings.TrimSpace(dom), "/"))
		if d == "" {
			continue
		}
		if lower == d || lower == "https://"+d || lower == "http://"+d {
			return true
		}
	}
	return strings.HasPrefix(lower, "http://localhost:") ||
		strings.HasPrefix(lower, "http://127.0.0.1:")
}

func (h *Handler) extractSessionToken(r *http.Request, allowQueryToken bool) string {
	if c, err := r.Cookie(sessionCookie); err == nil && strings.TrimSpace(c.Value) != "" {
		return strings.TrimSpace(c.Value)
	}
	if t := strings.TrimSpace(r.Header.Get("X-Session-Token")); t != "" {
		return t
	}
	if t := extractBearer(r.Header.Get("Authorization")); t != "" {
		return t
	}
	if allowQueryToken {
		if t := strings.TrimSpace(r.URL.Query().Get("token")); t != "" {
			return t
		}
	}
	return ""
}

func (h *Handler) requireAuth(next http.HandlerFunc, allowQueryToken bool) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		expected := strings.TrimSpace(h.cfg.APIToken)
		providedAPI := strings.TrimSpace(r.Header.Get("X-API-Key"))
		if providedAPI == "" {
			providedAPI = extractBearer(r.Header.Get("Authorization"))
		}
		if providedAPI == "" && allowQueryToken {
			providedAPI = strings.TrimSpace(r.URL.Query().Get("token"))
		}

		// 1. Check user session token (cookie or header)
		if sessToken := h.extractSessionToken(r, allowQueryToken); sessToken != "" {
			if user, err := h.store.GetSessionUser(r.Context(), sessToken); err == nil && user != nil {
				ctx := context.WithValue(r.Context(), ctxUserKey, user)
				next(w, r.WithContext(ctx))
				return
			}
		}

		// 2. Check static AURIS_API_TOKEN
		if expected != "" && subtle.ConstantTimeCompare([]byte(providedAPI), []byte(expected)) == 1 {
			ctx := context.WithValue(r.Context(), ctxTokenAuthKey, true)
			next(w, r.WithContext(ctx))
			return
		}

		// 3. If no static token AND no registered users exist, allow open LAN mode
		userCount, _ := h.store.CountUsers(r.Context())
		if expected == "" && userCount == 0 {
			next(w, r)
			return
		}

		writeError(w, http.StatusUnauthorized, "Authentication required")
	}
}

func currentUserID(r *http.Request) string {
	if u, ok := r.Context().Value(ctxUserKey).(*db.User); ok && u != nil {
		return u.ID
	}
	return "default"
}

func (h *Handler) requireAdmin(next http.HandlerFunc) http.HandlerFunc {
	return h.requireAuth(func(w http.ResponseWriter, r *http.Request) {
		if isToken, _ := r.Context().Value(ctxTokenAuthKey).(bool); isToken {
			next(w, r)
			return
		}
		if u, ok := r.Context().Value(ctxUserKey).(*db.User); ok && u != nil && strings.EqualFold(u.Role, "admin") {
			next(w, r)
			return
		}
		userCount, _ := h.store.CountUsers(r.Context())
		if h.cfg.APIToken == "" && userCount == 0 {
			next(w, r)
			return
		}
		writeError(w, http.StatusForbidden, "Admin privileges required")
	}, false)
}

func (h *Handler) isRegistrationAllowed(ctx context.Context) bool {
	if val, ok, err := h.store.GetSetting(ctx, "allow_registration"); err == nil && ok {
		return val == "true"
	}
	return h.cfg.AllowRegistration
}

func (h *Handler) handleAuthStatus(w http.ResponseWriter, r *http.Request) {
	count, _ := h.store.CountUsers(r.Context())
	var currentUser *db.User
	if tok := h.extractSessionToken(r, false); tok != "" {
		currentUser, _ = h.store.GetSessionUser(r.Context(), tok)
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"has_users":          count > 0,
		"auth_required":      h.cfg.APIToken != "" || count > 0,
		"allow_registration": h.isRegistrationAllowed(r.Context()),
		"user":               currentUser,
	})
}

func (h *Handler) handleRegister(w http.ResponseWriter, r *http.Request) {
	if !h.isRegistrationAllowed(r.Context()) {
		writeError(w, http.StatusForbidden, "Public registration is disabled")
		return
	}
	ip := clientIP(r)
	regKey := "reg:" + ip
	now := time.Now().UTC()
	if ok, retry := h.limiter.check(regKey, now); !ok {
		w.Header().Set("Retry-After", strconv.Itoa(int(retry.Seconds())+1))
		writeError(w, http.StatusTooManyRequests, "Too many registration attempts. Try again later.")
		return
	}
	var body struct {
		Username string `json:"username"`
		Password string `json:"password"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	username := strings.TrimSpace(body.Username)
	if len(username) < 3 {
		writeError(w, http.StatusBadRequest, "Username must be at least 3 characters")
		return
	}
	if len(body.Password) < 4 {
		writeError(w, http.StatusBadRequest, "Password must be at least 4 characters")
		return
	}

	existing, err := h.store.GetUserByUsername(r.Context(), username)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to check user")
		return
	}
	if existing != nil {
		writeError(w, http.StatusConflict, "Username already exists")
		return
	}

	hash, err := bcrypt.GenerateFromPassword([]byte(body.Password), bcrypt.DefaultCost)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to hash password")
		return
	}

	count, _ := h.store.CountUsers(r.Context())
	role := "user"
	if count == 0 {
		role = "admin"
	}

	uid, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to generate user ID")
		return
	}
	createdAt := now.Format(time.RFC3339Nano)
	user := db.User{
		ID:           uid,
		Username:     strings.ToLower(username),
		PasswordHash: string(hash),
		Role:         role,
		CreatedAt:    createdAt,
	}
	if err := h.store.CreateUser(r.Context(), user); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to create user")
		return
	}
	h.limiter.recordFailure(regKey, now, 5, 15*time.Minute)

	h.issueSessionResponse(w, r, user, http.StatusCreated)
}

func (h *Handler) handleLogin(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Username string `json:"username"`
		Password string `json:"password"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	ip := clientIP(r)
	loginKey := "login:" + ip + ":" + strings.ToLower(strings.TrimSpace(body.Username))
	now := time.Now().UTC()
	if ok, retry := h.limiter.check(loginKey, now); !ok {
		w.Header().Set("Retry-After", strconv.Itoa(int(retry.Seconds())+1))
		writeError(w, http.StatusTooManyRequests, "Too many failed login attempts. Try again later.")
		return
	}
	user, err := h.store.GetUserByUsername(r.Context(), body.Username)
	if err != nil || user == nil {
		h.limiter.recordFailure(loginKey, now, 5, 5*time.Minute)
		writeError(w, http.StatusUnauthorized, "Invalid username or password")
		return
	}
	if err := bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(body.Password)); err != nil {
		h.limiter.recordFailure(loginKey, now, 5, 5*time.Minute)
		writeError(w, http.StatusUnauthorized, "Invalid username or password")
		return
	}
	h.limiter.reset(loginKey)
	h.issueSessionResponse(w, r, *user, http.StatusOK)
}

func (h *Handler) issueSessionResponse(w http.ResponseWriter, r *http.Request, user db.User, status int) {
	tok, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to generate session")
		return
	}
	now := time.Now().UTC()
	exp := now.Add(30 * 24 * time.Hour)
	if err := h.store.CreateSession(r.Context(), tok, user.ID, exp.Format(time.RFC3339Nano), now.Format(time.RFC3339Nano)); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to create session")
		return
	}

	isHTTPS := r.TLS != nil || strings.EqualFold(r.Header.Get("X-Forwarded-Proto"), "https")
	http.SetCookie(w, &http.Cookie{
		Name:     sessionCookie,
		Value:    tok,
		Path:     "/",
		HttpOnly: true,
		Secure:   isHTTPS,
		SameSite: http.SameSiteLaxMode,
		MaxAge:   30 * 24 * 3600,
	})
	writeJSON(w, status, map[string]any{
		"token": tok,
		"user":  user,
	})
}

func (h *Handler) handleLogout(w http.ResponseWriter, r *http.Request) {
	if tok := h.extractSessionToken(r, false); tok != "" {
		_ = h.store.DeleteSession(r.Context(), tok)
	}
	http.SetCookie(w, &http.Cookie{
		Name:     sessionCookie,
		Value:    "",
		Path:     "/",
		HttpOnly: true,
		MaxAge:   -1,
	})
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (h *Handler) handleCatalogSearch(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query().Get("q")
	res, err := catalog.Search(r.Context(), q)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, res)
}

func (h *Handler) handleCatalogAlbum(w http.ResponseWriter, r *http.Request) {
	tracks, err := catalog.AlbumTracks(r.Context(), r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, tracks)
}

func (h *Handler) handleCatalogArtist(w http.ResponseWriter, r *http.Request) {
	tracks, err := catalog.ArtistTopTracks(r.Context(), r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, tracks)
}

func (h *Handler) handleSyncLibrary(w http.ResponseWriter, r *http.Request) {
	uid := currentUserID(r)
	favs, err := h.store.ListUserFavorites(r.Context(), uid)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load favorites")
		return
	}
	playlists, err := h.store.ListUserPlaylists(r.Context(), uid)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load playlists")
		return
	}
	history, err := h.store.ListUserHistory(r.Context(), uid, 100)
	if err != nil {
		history = make([]json.RawMessage, 0)
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"favorites": favs,
		"playlists": playlists,
		"history":   history,
	})
}

func (h *Handler) handleSyncRecordHistory(w http.ResponseWriter, r *http.Request) {
	var body struct {
		TrackID string          `json:"track_id"`
		Track   json.RawMessage `json:"track"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body); err != nil || strings.TrimSpace(body.TrackID) == "" {
		writeError(w, http.StatusBadRequest, "Invalid history payload")
		return
	}
	if err := h.store.RecordUserHistory(
		r.Context(),
		currentUserID(r),
		body.TrackID,
		string(body.Track),
		time.Now().UTC().Format(time.RFC3339Nano),
	); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to record history")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"recorded": true})
}

func (h *Handler) handleSyncToggleFavorite(w http.ResponseWriter, r *http.Request) {
	var body struct {
		TrackID string          `json:"track_id"`
		Track   json.RawMessage `json:"track"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body); err != nil || strings.TrimSpace(body.TrackID) == "" {
		writeError(w, http.StatusBadRequest, "Invalid favorite payload")
		return
	}
	added, err := h.store.ToggleUserFavorite(
		r.Context(),
		currentUserID(r),
		body.TrackID,
		string(body.Track),
		time.Now().UTC().Format(time.RFC3339Nano),
	)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to toggle favorite")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"added": added})
}

func (h *Handler) handleSyncUpsertPlaylist(w http.ResponseWriter, r *http.Request) {
	var pl db.SavedPlaylist
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 4<<20)).Decode(&pl); err != nil || strings.TrimSpace(pl.ID) == "" {
		writeError(w, http.StatusBadRequest, "Invalid playlist payload")
		return
	}
	if pl.UpdatedAt == "" {
		pl.UpdatedAt = time.Now().UTC().Format(time.RFC3339Nano)
	}
	if err := h.store.UpsertUserPlaylist(r.Context(), currentUserID(r), pl); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to sync playlist")
		return
	}
	writeJSON(w, http.StatusOK, pl)
}

func (h *Handler) handleSyncImportPlaylistFile(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, 32<<20)
	if err := r.ParseMultipartForm(32 << 20); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid multipart upload (max 32 MB)")
		return
	}
	file, header, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, "Missing 'file' field")
		return
	}
	defer file.Close()

	rawBytes, err := io.ReadAll(file)
	if err != nil || len(rawBytes) == 0 {
		writeError(w, http.StatusBadRequest, "Failed to read uploaded file")
		return
	}

	customName := strings.TrimSpace(r.FormValue("name"))
	fileName := strings.ToLower(header.Filename)
	trimmed := strings.TrimSpace(string(rawBytes))

	var tracks []db.PlaylistTrack
	var title string
	var cover string

	if strings.HasSuffix(fileName, ".json") || strings.HasPrefix(trimmed, "{") || strings.HasPrefix(trimmed, "[") {
		var ytdlp struct {
			Title      string `json:"title"`
			WebpageURL string `json:"webpage_url"`
			Entries    []struct {
				ID         string  `json:"id"`
				Title      string  `json:"title"`
				Uploader   string  `json:"uploader"`
				Channel    string  `json:"channel"`
				Duration   float64 `json:"duration"`
				URL        string  `json:"url"`
				WebpageURL string  `json:"webpage_url"`
				Thumbnail  string  `json:"thumbnail"`
				Thumbnails []struct {
					URL string `json:"url"`
				} `json:"thumbnails"`
			} `json:"entries"`
		}
		if err := json.Unmarshal(rawBytes, &ytdlp); err != nil || len(ytdlp.Entries) == 0 {
			writeError(w, http.StatusBadRequest, "Invalid yt-dlp JSON or empty entries")
			return
		}
		title = strings.TrimSpace(ytdlp.Title)
		seen := make(map[string]struct{}, len(ytdlp.Entries))
		for _, e := range ytdlp.Entries {
			vid := strings.TrimSpace(e.ID)
			vURL := strings.TrimSpace(e.WebpageURL)
			if vURL == "" {
				vURL = strings.TrimSpace(e.URL)
			}
			if vURL == "" && vid != "" {
				vURL = "https://www.youtube.com/watch?v=" + vid
			}
			if vid == "" && vURL == "" {
				continue
			}
			tid := "yt_" + vid
			if vid == "" {
				tid = "yt_" + fmt.Sprintf("%x", len(tracks)+1)
			}
			if _, ok := seen[tid]; ok {
				continue
			}
			seen[tid] = struct{}{}

			artist := strings.TrimSpace(e.Channel)
			if artist == "" {
				artist = strings.TrimSpace(e.Uploader)
			}
			artist = strings.TrimSuffix(artist, " - Topic")
			if artist == "" {
				artist = "YouTube"
			}
			thumb := strings.TrimSpace(e.Thumbnail)
			if thumb == "" && len(e.Thumbnails) > 0 {
				thumb = strings.TrimSpace(e.Thumbnails[len(e.Thumbnails)-1].URL)
			}
			if cover == "" && thumb != "" {
				cover = thumb
			}
			tName := strings.TrimSpace(e.Title)
			if tName == "" {
				tName = "Untitled"
			}
			tracks = append(tracks, db.PlaylistTrack{
				ID:         tid,
				Title:      tName,
				Artist:     artist,
				DurationMs: int64(e.Duration * 1000),
				ArtworkURI: thumb,
				Source:     "YOUTUBE",
				YouTubeURL: vURL,
			})
		}
	} else {
		reader := csv.NewReader(strings.NewReader(trimmed))
		rows, err := reader.ReadAll()
		if err != nil || len(rows) == 0 {
			writeError(w, http.StatusBadRequest, "Invalid CSV file")
			return
		}
		vidCol := 0
		titleCol := -1
		albumCol := -1
		artistCol := -1
		hasHeader := false
		for i, col := range rows[0] {
			lc := strings.ToLower(strings.TrimSpace(col))
			if strings.Contains(lc, "video") || strings.Contains(lc, "vídeo") || lc == "id" {
				if lc == "id do vídeo" || lc == "video id" || lc == "id" {
					vidCol = i
				}
				hasHeader = true
			}
			switch lc {
			case "song title", "title":
				titleCol = i
				hasHeader = true
			case "album title", "album":
				albumCol = i
			case "artist name 1", "artist":
				artistCol = i
			}
		}
		startRow := 0
		if len(rows) > 1 && hasHeader {
			startRow = 1
		}
		seen := make(map[string]struct{})
		for _, row := range rows[startRow:] {
			if vidCol >= len(row) {
				continue
			}
			vid := strings.TrimSpace(row[vidCol])
			if vid == "" || strings.EqualFold(vid, "Video ID") || strings.EqualFold(vid, "ID do vídeo") {
				continue
			}
			vURL := vid
			if !strings.HasPrefix(vid, "http") {
				vURL = "https://www.youtube.com/watch?v=" + vid
			} else {
				vid = strings.TrimPrefix(vid, "https://www.youtube.com/watch?v=")
			}
			tid := "yt_" + vid
			if _, ok := seen[tid]; ok {
				continue
			}
			seen[tid] = struct{}{}
			tTitle := "YouTube Track (" + vid + ")"
			if titleCol >= 0 && titleCol < len(row) && strings.TrimSpace(row[titleCol]) != "" {
				tTitle = strings.TrimSpace(row[titleCol])
			}
			tArtist := "YouTube"
			if artistCol >= 0 && artistCol < len(row) && strings.TrimSpace(row[artistCol]) != "" {
				tArtist = strings.TrimSpace(row[artistCol])
			}
			tAlbum := ""
			if albumCol >= 0 && albumCol < len(row) {
				tAlbum = strings.TrimSpace(row[albumCol])
			}
			tracks = append(tracks, db.PlaylistTrack{
				ID:         tid,
				Title:      tTitle,
				Artist:     tArtist,
				Album:      tAlbum,
				ArtworkURI: "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg",
				Source:     "YOUTUBE",
				YouTubeURL: vURL,
			})
		}
	}

	if len(tracks) == 0 {
		writeError(w, http.StatusBadRequest, "No tracks found in uploaded file")
		return
	}

	if customName != "" {
		title = customName
	}
	if title == "" {
		title = strings.TrimSuffix(header.Filename, filepath.Ext(header.Filename))
		if title == "" {
			title = "Imported Playlist"
		}
	}
	plIDHex, _ := newHexID()
	pl := db.SavedPlaylist{
		ID:        "yt_import_" + plIDHex[:12],
		Name:      title,
		ImageURL:  cover,
		Tracks:    tracks,
		UpdatedAt: time.Now().UTC().Format(time.RFC3339Nano),
	}
	if err := h.store.UpsertUserPlaylist(r.Context(), currentUserID(r), pl); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to save imported playlist")
		return
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"id":          pl.ID,
		"name":        pl.Name,
		"track_count": len(pl.Tracks),
	})
}

func (h *Handler) handleRemoteHeartbeat(w http.ResponseWriter, r *http.Request) {
	var info remote.DeviceInfo
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 64<<10)).Decode(&info); err != nil || strings.TrimSpace(info.DeviceID) == "" {
		writeError(w, http.StatusBadRequest, "Missing device_id")
		return
	}
	if info.DeviceName == "" {
		info.DeviceName = "Android Phone"
	}
	cmds := h.hub.Heartbeat(currentUserID(r), info)
	writeJSON(w, http.StatusOK, map[string]any{"commands": cmds})
}

func (h *Handler) handleRemoteDevices(w http.ResponseWriter, r *http.Request) {
	devices := h.hub.ListDevices(currentUserID(r))
	writeJSON(w, http.StatusOK, devices)
}

func (h *Handler) handleRemoteCommand(w http.ResponseWriter, r *http.Request) {
	var body struct {
		DeviceID   string          `json:"device_id"`
		Action     string          `json:"action"`
		Tracks     json.RawMessage `json:"tracks"`
		StartIndex int             `json:"start_index"`
		PositionMs int64           `json:"position_ms"`
		Volume     float64         `json:"volume"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 2<<20)).Decode(&body); err != nil || strings.TrimSpace(body.DeviceID) == "" {
		writeError(w, http.StatusBadRequest, "Invalid remote command payload")
		return
	}
	cmdID, _ := newHexID()
	ok := h.hub.Enqueue(currentUserID(r), body.DeviceID, remote.Command{
		ID:         cmdID,
		Action:     body.Action,
		Tracks:     body.Tracks,
		StartIndex: body.StartIndex,
		PositionMs: body.PositionMs,
		Volume:     body.Volume,
	})
	if !ok {
		writeError(w, http.StatusNotFound, "Target device is offline")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"queued": true, "id": cmdID})
}

func (h *Handler) handleHealth(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"status":        "ok",
		"server_name":   h.cfg.ServerName,
		"version":       h.cfg.Version,
		"auth_required": h.cfg.APIToken != "",
	})
}

func (h *Handler) handlePing(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"status":      "ok",
		"server_name": h.cfg.ServerName,
		"version":     h.cfg.Version,
	})
}

func (h *Handler) handleStats(w http.ResponseWriter, r *http.Request) {
	stats, err := h.store.GetStats(r.Context(), h.cfg)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to read stats")
		return
	}
	writeJSON(w, http.StatusOK, stats)
}

func (h *Handler) handleScanLibrary(w http.ResponseWriter, r *http.Request) {
	result, err := scanner.ScanLibrary(r.Context(), h.cfg, h.store)
	if err != nil {
		writeError(w, http.StatusInternalServerError, fmt.Sprintf("Failed to scan library: %v", err))
		return
	}
	writeJSON(w, http.StatusOK, result)
}

func (h *Handler) handleListTracks(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query().Get("q")
	spotifyID := r.URL.Query().Get("spotify_id")
	source := r.URL.Query().Get("source")
	tracks, err := h.store.ListTracks(r.Context(), q, spotifyID, source)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to list tracks")
		return
	}
	writeJSON(w, http.StatusOK, tracks)
}

func (h *Handler) handleStreamTrack(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	track, err := h.store.GetTrack(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load track")
		return
	}
	if track == nil {
		writeError(w, http.StatusNotFound, "Track not found")
		return
	}

	filePath, err := h.cfg.ResolveTrackPath(track.Source, track.FileName)
	if err != nil {
		writeError(w, http.StatusBadRequest, "Invalid track file path")
		return
	}
	f, err := os.Open(filePath)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			writeError(w, http.StatusNotFound, "Audio file missing")
			return
		}
		writeError(w, http.StatusInternalServerError, "Failed to open audio file")
		return
	}
	defer f.Close()

	info, err := f.Stat()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to stat audio file")
		return
	}

	downloadName := fmt.Sprintf("%s - %s%s", track.Artist, track.Title, filepath.Ext(filePath))
	w.Header().Set("Content-Type", track.MimeType)
	dispType := "inline"
	if r.URL.Query().Get("download") == "1" {
		dispType = "attachment"
	}
	if disp := mime.FormatMediaType(dispType, map[string]string{"filename": downloadName}); disp != "" {
		w.Header().Set("Content-Disposition", disp)
	}
	http.ServeContent(w, r, downloadName, info.ModTime(), f)
}

func (h *Handler) handleGetCover(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	track, err := h.store.GetTrack(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load track")
		return
	}
	if track == nil {
		writeError(w, http.StatusNotFound, "Cover not found")
		return
	}

	if track.CoverFile != nil && *track.CoverFile != "" {
		coverPath := filepath.Join(h.cfg.CoversDir(), filepath.Base(*track.CoverFile))
		if f, err := os.Open(coverPath); err == nil {
			defer f.Close()
			if info, err := f.Stat(); err == nil {
				mediaType := allowedCoverExtensions[strings.ToLower(filepath.Ext(coverPath))]
				if mediaType == "" {
					mediaType = "image/jpeg"
				}
				w.Header().Set("Content-Type", mediaType)
				http.ServeContent(w, r, filepath.Base(coverPath), info.ModTime(), f)
				return
			}
		}
	}

	// Fallback 1: extract embedded cover art directly from the audio file
	if audioPath, err := h.cfg.ResolveTrackPath(track.Source, track.FileName); err == nil {
		if f, err := os.Open(audioPath); err == nil {
			defer f.Close()
			if meta, err := tag.ReadFrom(f); err == nil && meta != nil && meta.Picture() != nil {
				pic := meta.Picture()
				if len(pic.Data) > 0 {
					mimeType := pic.MIMEType
					if mimeType == "" {
						mimeType = "image/jpeg"
					}
					w.Header().Set("Content-Type", mimeType)
					_, _ = w.Write(pic.Data)
					return
				}
			}
		}
	}

	// Fallback 2: lookup artwork in catalog and cache it locally
	q := strings.TrimSpace(track.Artist + " " + track.Title)
	if strings.EqualFold(track.Artist, "Unknown Artist") || strings.EqualFold(track.Artist, "YouTube") {
		q = track.Title
	}
	if res, err := catalog.Search(r.Context(), q); err == nil {
		var artURL string
		for _, tr := range res.Tracks {
			if tr.ArtworkURI != "" {
				artURL = tr.ArtworkURI
				break
			}
		}
		if artURL != "" {
			if coverName, coverPath := h.downloadCoverFromURL(r.Context(), track.ID, artURL); coverName != "" {
				_ = h.store.SetTrackCover(r.Context(), track.ID, coverName)
				http.ServeFile(w, r, coverPath)
				return
			}
		}
	}

	writeError(w, http.StatusNotFound, "Cover not found")
}

func (h *Handler) handleUploadTrack(w http.ResponseWriter, r *http.Request) {
	maxBody := h.cfg.MaxUploadBytes() + uploadFormHeadroom
	r.Body = http.MaxBytesReader(w, r.Body, maxBody)

	if err := r.ParseMultipartForm(16 << 20); err != nil {
		var maxErr *http.MaxBytesError
		if errors.As(err, &maxErr) {
			writeError(w, http.StatusRequestEntityTooLarge, fmt.Sprintf("File exceeds max upload limit (%d MB)", h.cfg.MaxUploadMB))
			return
		}
		writeError(w, http.StatusBadRequest, "Invalid multipart form data")
		return
	}
	defer func() {
		if r.MultipartForm != nil {
			_ = r.MultipartForm.RemoveAll()
		}
	}()

	audioFile, audioHeader, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, "Missing audio 'file' field")
		return
	}
	defer audioFile.Close()

	originalName := audioHeader.Filename
	if originalName == "" {
		originalName = "audio.mp3"
	}
	ext := strings.ToLower(filepath.Ext(originalName))
	mimeType, ok := allowedAudioExtensions[ext]
	if !ok {
		writeError(w, http.StatusBadRequest, fmt.Sprintf("Unsupported audio format '%s'", ext))
		return
	}

	trackID, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to generate track ID")
		return
	}

	normSource, targetDir, relPrefix := h.routeUploadFolder(r.FormValue("source"))
	if err := os.MkdirAll(targetDir, 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to prepare target directory")
		return
	}

	storedName := trackID + ext
	relFileName := relPrefix + "/" + storedName
	audioPath := filepath.Join(targetDir, storedName)
	fileSize, err := saveLimitedFile(audioFile, audioPath, h.cfg.MaxUploadBytes())
	if err != nil {
		if errors.Is(err, errFileTooLarge) {
			writeError(w, http.StatusRequestEntityTooLarge, fmt.Sprintf("File exceeds max upload limit (%d MB)", h.cfg.MaxUploadMB))
			return
		}
		writeError(w, http.StatusInternalServerError, "Failed to save audio file")
		return
	}

	var coverFilePtr *string
	var coverPath string
	if coverFile, coverHeader, coverErr := r.FormFile("cover"); coverErr == nil {
		defer coverFile.Close()
		savedCover, savedPath, err := h.saveCoverIfValid(trackID, coverFile, coverHeader)
		if err != nil {
			_ = os.Remove(audioPath)
			if errors.Is(err, errFileTooLarge) {
				writeError(w, http.StatusRequestEntityTooLarge, "Cover image exceeds 10 MB limit")
				return
			}
			writeError(w, http.StatusInternalServerError, "Failed to save cover image")
			return
		}
		if savedCover != "" {
			coverFilePtr = &savedCover
			coverPath = savedPath
		}
	}

	tagTitle, tagArtist, tagAlbum := readAudioTags(audioPath)
	if coverFilePtr == nil {
		if savedCover, savedPath := h.extractEmbeddedCover(trackID, audioPath); savedCover != "" {
			coverFilePtr = &savedCover
			coverPath = savedPath
		}
	}
	fallbackTitle, fallbackArtist := parseFilenameFallback(originalName)

	title := firstNonEmpty(r.FormValue("title"), tagTitle, fallbackTitle)
	artist := firstNonEmpty(r.FormValue("artist"), tagArtist, fallbackArtist)
	album := firstNonEmpty(r.FormValue("album"), tagAlbum)

	var durationMs int64
	if raw := strings.TrimSpace(r.FormValue("duration_ms")); raw != "" {
		if parsed, err := strconv.ParseInt(raw, 10, 64); err == nil && parsed > 0 {
			durationMs = parsed
		}
	}

	var spotifyIDPtr *string
	if sid := strings.TrimSpace(r.FormValue("spotify_id")); sid != "" {
		spotifyIDPtr = &sid
	}

	record := db.Track{
		ID:         trackID,
		Title:      title,
		Artist:     artist,
		Album:      album,
		DurationMs: durationMs,
		SpotifyID:  spotifyIDPtr,
		Source:     normSource,
		FileName:   relFileName,
		MimeType:   mimeType,
		FileSize:   fileSize,
		CoverFile:  coverFilePtr,
		CreatedAt:  time.Now().UTC().Format(time.RFC3339Nano),
	}

	if err := h.store.InsertTrack(r.Context(), record); err != nil {
		_ = os.Remove(audioPath)
		if coverPath != "" {
			_ = os.Remove(coverPath)
		}
		writeError(w, http.StatusInternalServerError, "Failed to persist track metadata")
		return
	}

	writeJSON(w, http.StatusCreated, record)
}

func (h *Handler) handleYouTubeResolve(w http.ResponseWriter, r *http.Request) {
	var body struct {
		URL    string `json:"url"`
		Query  string `json:"query"`
		Title  string `json:"title"`
		Artist string `json:"artist"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	videoURL := strings.TrimSpace(body.URL)
	if videoURL != "" && !strings.HasPrefix(videoURL, "http://") && !strings.HasPrefix(videoURL, "https://") {
		writeError(w, http.StatusBadRequest, "Invalid URL scheme")
		return
	}
	if videoURL == "" {
		query := strings.TrimSpace(body.Query)
		if query == "" && strings.TrimSpace(body.Title) != "" {
			query = strings.TrimSpace(body.Artist + " - " + body.Title + " audio")
		}
		if query == "" {
			writeError(w, http.StatusBadRequest, "Informe 'url' ou 'query'")
			return
		}
		found, err := youtube.SearchFirstVideoURL(r.Context(), query)
		if err != nil {
			writeError(w, http.StatusNotFound, err.Error())
			return
		}
		videoURL = found
	}
	resolved, err := youtube.ResolveAudioStream(r.Context(), videoURL)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, resolved)
}

func (h *Handler) handleYouTubeVideoID(w http.ResponseWriter, r *http.Request) {
	rawURL := strings.TrimSpace(r.URL.Query().Get("url"))
	if rawURL != "" {
		if vid := extractYouTubeVideoID(rawURL); vid != "" {
			writeJSON(w, http.StatusOK, map[string]string{"video_id": vid})
			return
		}
	}
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeError(w, http.StatusBadRequest, "Missing query")
		return
	}
	key := strings.ToLower(q)
	h.coverMu.RLock()
	cached, ok := h.videoIDCache[key]
	h.coverMu.RUnlock()
	if ok {
		writeJSON(w, http.StatusOK, map[string]string{"video_id": cached})
		return
	}
	found, err := youtube.SearchFirstVideoURL(r.Context(), q)
	if err != nil {
		writeError(w, http.StatusNotFound, err.Error())
		return
	}
	vid := extractYouTubeVideoID(found)
	h.coverMu.Lock()
	h.videoIDCache[key] = vid
	h.coverMu.Unlock()
	writeJSON(w, http.StatusOK, map[string]string{"video_id": vid})
}

func (h *Handler) handleYouTubeVideoProxy(w http.ResponseWriter, r *http.Request) {
	raw := strings.TrimSpace(r.URL.Query().Get("u"))
	if raw == "" || (!strings.HasPrefix(raw, "https://") && !strings.HasPrefix(raw, "http://")) {
		writeError(w, http.StatusBadRequest, "Invalid video URL")
		return
	}
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, raw, nil)
	if err != nil {
		writeError(w, http.StatusBadRequest, "Invalid video URL")
		return
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
	if rng := r.Header.Get("Range"); rng != "" {
		req.Header.Set("Range", rng)
	}
	client := &http.Client{Timeout: 0}
	resp, err := client.Do(req)
	if err != nil {
		writeError(w, http.StatusBadGateway, "Failed to stream video")
		return
	}
	defer resp.Body.Close()

	for _, hdr := range []string{"Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"} {
		if val := resp.Header.Get(hdr); val != "" {
			w.Header().Set(hdr, val)
		}
	}
	if w.Header().Get("Content-Type") == "" {
		w.Header().Set("Content-Type", "video/mp4")
	}
	w.WriteHeader(resp.StatusCode)
	_, _ = io.Copy(w, resp.Body)
}

func (h *Handler) handleYouTubeSearch(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeJSON(w, http.StatusOK, []any{})
		return
	}
	items, err := youtube.SearchVideos(r.Context(), q, 15)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, items)
}

func (h *Handler) handleYouTubeDownload(w http.ResponseWriter, r *http.Request) {
	var body struct {
		URL        string `json:"url"`
		Query      string `json:"query"`
		Title      string `json:"title"`
		Artist     string `json:"artist"`
		Album      string `json:"album"`
		SpotifyID  string `json:"spotify_id"`
		Source     string `json:"source"`
		ArtworkURL string `json:"artwork_url"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}

	videoURL := strings.TrimSpace(body.URL)
	if videoURL != "" && !strings.HasPrefix(videoURL, "http://") && !strings.HasPrefix(videoURL, "https://") {
		writeError(w, http.StatusBadRequest, "Invalid URL scheme")
		return
	}
	if videoURL == "" {
		query := strings.TrimSpace(body.Query)
		if query == "" && strings.TrimSpace(body.Title) != "" {
			query = strings.TrimSpace(body.Artist + " - " + body.Title + " audio")
		}
		if query == "" {
			writeError(w, http.StatusBadRequest, "Informe 'url' ou 'query'")
			return
		}
		found, err := youtube.SearchFirstVideoURL(r.Context(), query)
		if err != nil {
			writeError(w, http.StatusNotFound, err.Error())
			return
		}
		videoURL = found
	}

	normSource := "youtube"
	destDir := h.cfg.MediaYouTubeDir()
	relPrefix := "youtube"
	if strings.EqualFold(strings.TrimSpace(body.Source), "spotify") {
		normSource = "spotify"
		destDir = h.cfg.MediaSpotifyDir()
		relPrefix = "spotify"
	}

	trackID, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to generate track ID")
		return
	}

	dl, err := youtube.DownloadAudio(r.Context(), videoURL, destDir, trackID)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}

	var spotifyIDPtr *string
	if sid := strings.TrimSpace(body.SpotifyID); sid != "" {
		spotifyIDPtr = &sid
	}

	var coverFilePtr *string
	artURL := strings.TrimSpace(body.ArtworkURL)
	if artURL == "" {
		if vid := extractYouTubeVideoID(videoURL); vid != "" {
			artURL = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg"
		}
	}
	if artURL != "" {
		if coverName, _ := h.downloadCoverFromURL(r.Context(), trackID, artURL); coverName != "" {
			coverFilePtr = &coverName
		}
	}

	record := db.Track{
		ID:         trackID,
		Title:      firstNonEmpty(body.Title, dl.Title, "Sem título"),
		Artist:     firstNonEmpty(body.Artist, dl.Artist, "YouTube"),
		Album:      strings.TrimSpace(body.Album),
		DurationMs: dl.DurationMs,
		SpotifyID:  spotifyIDPtr,
		Source:     normSource,
		FileName:   relPrefix + "/" + dl.FileName,
		MimeType:   dl.MimeType,
		FileSize:   dl.FileSize,
		CoverFile:  coverFilePtr,
		CreatedAt:  time.Now().UTC().Format(time.RFC3339Nano),
	}

	if err := h.store.InsertTrack(r.Context(), record); err != nil {
		_ = os.Remove(filepath.Join(destDir, dl.FileName))
		writeError(w, http.StatusInternalServerError, "Failed to persist track metadata")
		return
	}

	writeJSON(w, http.StatusCreated, record)
}

func (h *Handler) handleDeleteTrack(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	deleted, err := h.store.DeleteTrack(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to delete track")
		return
	}
	if deleted == nil {
		writeError(w, http.StatusNotFound, "Track not found")
		return
	}

	if resolved, err := h.cfg.ResolveTrackPath(deleted.Source, deleted.FileName); err == nil {
		_ = os.Remove(resolved)
	}
	if deleted.CoverFile != nil && *deleted.CoverFile != "" {
		_ = os.Remove(filepath.Join(h.cfg.CoversDir(), filepath.Base(*deleted.CoverFile)))
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"deleted": true,
		"id":      id,
	})
}

func (h *Handler) handleListPlaylists(w http.ResponseWriter, r *http.Request) {
	playlists, err := h.store.ListPlaylists(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to list playlists")
		return
	}
	writeJSON(w, http.StatusOK, playlists)
}

func (h *Handler) handleImportPlaylist(w http.ResponseWriter, r *http.Request) {
	var body struct {
		URL string `json:"url"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	playlist, err := spotify.ImportPublicLink(r.Context(), body.URL)
	if err != nil {
		writeError(w, http.StatusBadRequest, err.Error())
		return
	}
	if err := h.store.UpsertPlaylist(r.Context(), playlist); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to save playlist")
		return
	}
	writeJSON(w, http.StatusCreated, playlist)
}

func (h *Handler) handleSyncPlaylist(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	existing, err := h.store.GetPlaylist(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load playlist")
		return
	}
	if existing == nil {
		writeError(w, http.StatusNotFound, "Playlist not found")
		return
	}
	updated, err := spotify.ImportPublicLink(r.Context(), existing.SourceURL)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	updated.ID = existing.ID
	if err := h.store.UpsertPlaylist(r.Context(), updated); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to update playlist")
		return
	}
	writeJSON(w, http.StatusOK, updated)
}

func (h *Handler) handleDeletePlaylist(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	ok, err := h.store.DeletePlaylist(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to delete playlist")
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "Playlist not found")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true, "id": id})
}

func (h *Handler) routeUploadFolder(rawSource string) (normSource, dir, relPrefix string) {
	switch strings.ToLower(strings.TrimSpace(rawSource)) {
	case "spotify", "app_download":
		return "spotify", h.cfg.MediaSpotifyDir(), "spotify"
	case "youtube":
		return "youtube", h.cfg.MediaYouTubeDir(), "youtube"
	default:
		return "upload", h.cfg.MediaUploadsDir(), "uploads"
	}
}

func (h *Handler) saveCoverIfValid(trackID string, file multipart.File, header *multipart.FileHeader) (string, string, error) {
	if header == nil || header.Filename == "" {
		return "", "", nil
	}
	ext := strings.ToLower(filepath.Ext(header.Filename))
	if _, ok := allowedCoverExtensions[ext]; !ok {
		return "", "", nil
	}
	name := trackID + ext
	dest := filepath.Join(h.cfg.CoversDir(), name)
	if _, err := saveLimitedFile(file, dest, maxCoverBytes); err != nil {
		return "", "", err
	}
	return name, dest, nil
}

var errFileTooLarge = errors.New("file exceeds max upload limit")

func saveLimitedFile(src io.Reader, dest string, maxBytes int64) (int64, error) {
	out, err := os.Create(dest)
	if err != nil {
		return 0, err
	}
	cleanup := func() {
		_ = out.Close()
		_ = os.Remove(dest)
	}

	written, err := io.Copy(out, io.LimitReader(src, maxBytes+1))
	if err != nil {
		cleanup()
		return 0, err
	}
	if written > maxBytes {
		cleanup()
		return 0, errFileTooLarge
	}
	if err := out.Close(); err != nil {
		_ = os.Remove(dest)
		return 0, err
	}
	return written, nil
}

func extractYouTubeVideoID(rawURL string) string {
	if idx := strings.Index(rawURL, "v="); idx >= 0 {
		rest := rawURL[idx+2:]
		if amp := strings.IndexByte(rest, '&'); amp >= 0 {
			rest = rest[:amp]
		}
		if len(rest) == 11 {
			return rest
		}
	}
	if idx := strings.Index(rawURL, "youtu.be/"); idx >= 0 {
		rest := rawURL[idx+len("youtu.be/"):]
		if q := strings.IndexAny(rest, "?&/"); q >= 0 {
			rest = rest[:q]
		}
		if len(rest) == 11 {
			return rest
		}
	}
	return ""
}

func (h *Handler) downloadCoverFromURL(ctx context.Context, trackID, artURL string) (string, string) {
	if !strings.HasPrefix(artURL, "http://") && !strings.HasPrefix(artURL, "https://") {
		return "", ""
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, artURL, nil)
	if err != nil {
		return "", ""
	}
	client := &http.Client{Timeout: 8 * time.Second}
	resp, err := client.Do(req)
	if err != nil || resp.StatusCode != http.StatusOK {
		if resp != nil {
			resp.Body.Close()
		}
		return "", ""
	}
	defer resp.Body.Close()

	ext := ".jpg"
	ct := strings.ToLower(resp.Header.Get("Content-Type"))
	if strings.Contains(ct, "png") {
		ext = ".png"
	} else if strings.Contains(ct, "webp") {
		ext = ".webp"
	}
	name := trackID + ext
	dest := filepath.Join(h.cfg.CoversDir(), name)
	if _, err := saveLimitedFile(resp.Body, dest, maxCoverBytes); err != nil {
		return "", ""
	}
	return name, dest
}

func (h *Handler) extractEmbeddedCover(trackID, audioPath string) (string, string) {
	f, err := os.Open(audioPath)
	if err != nil {
		return "", ""
	}
	defer f.Close()
	meta, err := tag.ReadFrom(f)
	if err != nil || meta == nil || meta.Picture() == nil {
		return "", ""
	}
	pic := meta.Picture()
	if len(pic.Data) == 0 || int64(len(pic.Data)) > maxCoverBytes {
		return "", ""
	}
	ext := ".jpg"
	if strings.Contains(strings.ToLower(pic.MIMEType), "png") {
		ext = ".png"
	} else if strings.Contains(strings.ToLower(pic.MIMEType), "webp") {
		ext = ".webp"
	}
	name := trackID + ext
	dest := filepath.Join(h.cfg.CoversDir(), name)
	if err := os.WriteFile(dest, pic.Data, 0o644); err != nil {
		return "", ""
	}
	return name, dest
}

func readAudioTags(filePath string) (title, artist, album string) {
	f, err := os.Open(filePath)
	if err != nil {
		return "", "", ""
	}
	defer f.Close()

	meta, err := tag.ReadFrom(f)
	if err != nil || meta == nil {
		return "", "", ""
	}
	return strings.TrimSpace(meta.Title()), strings.TrimSpace(meta.Artist()), strings.TrimSpace(meta.Album())
}

func parseFilenameFallback(originalName string) (title, artist string) {
	base := filepath.Base(originalName)
	stem := strings.TrimSpace(strings.TrimSuffix(base, filepath.Ext(base)))
	if stem == "" {
		return "Untitled", "Unknown Artist"
	}
	if parts := strings.SplitN(stem, " - ", 2); len(parts) == 2 {
		a := strings.TrimSpace(parts[0])
		t := strings.TrimSpace(parts[1])
		if t == "" {
			t = stem
		}
		if a == "" {
			a = "Unknown Artist"
		}
		return t, a
	}
	return stem, "Unknown Artist"
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if trimmed := strings.TrimSpace(v); trimmed != "" {
			return trimmed
		}
	}
	return ""
}

func extractBearer(authorization string) string {
	parts := strings.SplitN(authorization, " ", 2)
	if len(parts) == 2 && strings.EqualFold(parts[0], "bearer") {
		return strings.TrimSpace(parts[1])
	}
	return ""
}

func newHexID() (string, error) {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "", err
	}
	return hex.EncodeToString(b[:]), nil
}

func writeJSON(w http.ResponseWriter, statusCode int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(statusCode)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeError(w http.ResponseWriter, statusCode int, message string) {
	writeJSON(w, statusCode, map[string]string{"detail": message})
}

func (h *Handler) handleCatalogCover(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeJSON(w, http.StatusOK, map[string]string{"artwork_url": ""})
		return
	}
	key := strings.ToLower(q)
	h.coverMu.RLock()
	cached, ok := h.coverCache[key]
	h.coverMu.RUnlock()
	if ok {
		writeJSON(w, http.StatusOK, map[string]string{"artwork_url": cached})
		return
	}
	var artURL string
	if res, err := catalog.Search(r.Context(), q); err == nil {
		for _, tr := range res.Tracks {
			if tr.ArtworkURI != "" {
				artURL = tr.ArtworkURI
				break
			}
		}
	}
	h.coverMu.Lock()
	h.coverCache[key] = artURL
	h.coverMu.Unlock()
	writeJSON(w, http.StatusOK, map[string]string{"artwork_url": artURL})
}

func (h *Handler) handleUpdateTrack(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	existing, err := h.store.GetTrack(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load track")
		return
	}
	if existing == nil {
		writeError(w, http.StatusNotFound, "Track not found")
		return
	}
	var body struct {
		Title  *string `json:"title"`
		Artist *string `json:"artist"`
		Album  *string `json:"album"`
		Source *string `json:"source"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	title := existing.Title
	if body.Title != nil && strings.TrimSpace(*body.Title) != "" {
		title = strings.TrimSpace(*body.Title)
	}
	artist := existing.Artist
	if body.Artist != nil && strings.TrimSpace(*body.Artist) != "" {
		artist = strings.TrimSpace(*body.Artist)
	}
	album := existing.Album
	if body.Album != nil {
		album = strings.TrimSpace(*body.Album)
	}
	source := existing.Source
	if body.Source != nil && strings.TrimSpace(*body.Source) != "" {
		source = strings.ToLower(strings.TrimSpace(*body.Source))
	}
	updated, err := h.store.UpdateTrackMetadata(r.Context(), id, title, artist, album, source)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to update track")
		return
	}
	writeJSON(w, http.StatusOK, updated)
}

func (h *Handler) handleSyncDeletePlaylist(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	uid := currentUserID(r)
	ok, err := h.store.DeleteUserPlaylist(r.Context(), uid, id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to delete playlist")
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "Playlist not found")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true, "id": id})
}

func (h *Handler) handleAdminGetSettings(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"allow_registration": h.isRegistrationAllowed(r.Context()),
		"env_default":        h.cfg.AllowRegistration,
	})
}

func (h *Handler) handleAdminUpdateSettings(w http.ResponseWriter, r *http.Request) {
	var body struct {
		AllowRegistration *bool `json:"allow_registration"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<14)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	if body.AllowRegistration != nil {
		val := "false"
		if *body.AllowRegistration {
			val = "true"
		}
		if err := h.store.SetSetting(r.Context(), "allow_registration", val); err != nil {
			writeError(w, http.StatusInternalServerError, "Failed to save setting")
			return
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"allow_registration": h.isRegistrationAllowed(r.Context()),
	})
}

func (h *Handler) handleAdminListUsers(w http.ResponseWriter, r *http.Request) {
	users, err := h.store.ListUsers(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to list users")
		return
	}
	writeJSON(w, http.StatusOK, users)
}

func (h *Handler) handleAdminCreateUser(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Username string `json:"username"`
		Password string `json:"password"`
		Role     string `json:"role"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	username := strings.TrimSpace(body.Username)
	if len(username) < 3 {
		writeError(w, http.StatusBadRequest, "Username must be at least 3 characters")
		return
	}
	if len(body.Password) < 4 {
		writeError(w, http.StatusBadRequest, "Password must be at least 4 characters")
		return
	}
	existing, err := h.store.GetUserByUsername(r.Context(), username)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to check user")
		return
	}
	if existing != nil {
		writeError(w, http.StatusConflict, "Username already exists")
		return
	}
	role := strings.ToLower(strings.TrimSpace(body.Role))
	if role != "admin" {
		role = "user"
	}
	hash, err := bcrypt.GenerateFromPassword([]byte(body.Password), bcrypt.DefaultCost)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to hash password")
		return
	}
	uid, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to generate user ID")
		return
	}
	user := db.User{
		ID:           uid,
		Username:     strings.ToLower(username),
		PasswordHash: string(hash),
		Role:         role,
		CreatedAt:    time.Now().UTC().Format(time.RFC3339Nano),
	}
	if err := h.store.CreateUser(r.Context(), user); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to create user")
		return
	}
	writeJSON(w, http.StatusCreated, user)
}

func (h *Handler) handleAdminUpdateUser(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	target, err := h.store.GetUserByID(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to load user")
		return
	}
	if target == nil {
		writeError(w, http.StatusNotFound, "User not found")
		return
	}
	var body struct {
		Role     string `json:"role"`
		Password string `json:"password"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<16)).Decode(&body); err != nil {
		writeError(w, http.StatusBadRequest, "Invalid JSON payload")
		return
	}
	if body.Role != "" {
		role := strings.ToLower(strings.TrimSpace(body.Role))
		if role != "admin" && role != "user" {
			writeError(w, http.StatusBadRequest, "Invalid role")
			return
		}
		if _, err := h.store.UpdateUserRole(r.Context(), id, role); err != nil {
			writeError(w, http.StatusInternalServerError, "Failed to update role")
			return
		}
	}
	if body.Password != "" {
		if len(body.Password) < 4 {
			writeError(w, http.StatusBadRequest, "Password must be at least 4 characters")
			return
		}
		hash, err := bcrypt.GenerateFromPassword([]byte(body.Password), bcrypt.DefaultCost)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "Failed to hash password")
			return
		}
		if _, err := h.store.UpdateUserPassword(r.Context(), id, string(hash)); err != nil {
			writeError(w, http.StatusInternalServerError, "Failed to update password")
			return
		}
	}
	updated, _ := h.store.GetUserByID(r.Context(), id)
	writeJSON(w, http.StatusOK, updated)
}

func (h *Handler) handleAdminDeleteUser(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if u, ok := r.Context().Value(ctxUserKey).(*db.User); ok && u != nil && u.ID == id {
		writeError(w, http.StatusBadRequest, "Cannot delete your own active account")
		return
	}
	ok, err := h.store.DeleteUser(r.Context(), id)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to delete user")
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "User not found")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true, "id": id})
}

func (h *Handler) handleCreateShare(w http.ResponseWriter, r *http.Request) {
	var body struct {
		ServerTrackID string          `json:"server_track_id"`
		Track         json.RawMessage `json:"track"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body); err != nil || len(body.Track) == 0 {
		writeError(w, http.StatusBadRequest, "Invalid share payload")
		return
	}
	fullID, err := newHexID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to create share link")
		return
	}
	shareID := fullID[:12]
	srvID := strings.TrimSpace(body.ServerTrackID)
	if err := h.store.CreateSharedTrack(r.Context(), shareID, string(body.Track), srvID, time.Now().UTC().Format(time.RFC3339Nano)); err != nil {
		writeError(w, http.StatusInternalServerError, "Failed to save shared track")
		return
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"id":  shareID,
		"url": "/s/" + shareID,
	})
}

func (h *Handler) handlePublicSharePage(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	trackJSON, _, found, err := h.store.GetSharedTrack(r.Context(), id)
	if err != nil || !found {
		http.NotFound(w, r)
		return
	}
	var tr struct {
		Title  string `json:"title"`
		Artist string `json:"artist"`
		Album  string `json:"album"`
	}
	_ = json.Unmarshal([]byte(trackJSON), &tr)
	if tr.Title == "" {
		tr.Title = "Auris Track"
	}
	if tr.Artist == "" {
		tr.Artist = "Auris"
	}

	safeID := html.EscapeString(id)
	safeTitle := html.EscapeString(tr.Title)
	safeArtist := html.EscapeString(tr.Artist)
	safeAlbum := html.EscapeString(tr.Album)
	safeServerName := html.EscapeString(h.cfg.ServerName)

	page := fmt.Sprintf(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>%s — %s | Auris</title>
  <style>
    :root { --bg:#080b12; --card:#121826; --border:rgba(255,255,255,0.12); --primary:#1db954; --text:#f8fafc; --muted:#94a3b8; }
    *{box-sizing:border-box;margin:0;padding:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif}
    body{min-height:100vh;display:grid;place-items:center;background:radial-gradient(circle at top,#132a1d 0%%,var(--bg) 55%%);color:var(--text);padding:20px}
    .card{width:min(410px,94vw);background:var(--card);border:1px solid var(--border);border-radius:24px;padding:28px;text-align:center;box-shadow:0 24px 60px rgba(0,0,0,.55)}
    .badge{display:inline-block;font-size:12px;font-weight:700;letter-spacing:.04em;color:#86efac;background:rgba(29,185,84,.16);border:1px solid rgba(29,185,84,.35);padding:4px 12px;border-radius:999px;margin-bottom:18px}
    .art{width:220px;height:220px;border-radius:18px;object-fit:cover;margin:0 auto 18px;display:block;background:#1e293b;box-shadow:0 12px 32px rgba(0,0,0,.45)}
    h1{font-size:1.35rem;margin-bottom:6px;line-height:1.25}
    .artist{color:var(--muted);font-size:.98rem;margin-bottom:4px}
    .album{color:var(--muted);font-size:.82rem;opacity:.8;margin-bottom:20px}
    .controls{display:flex;flex-direction:column;gap:12px;align-items:center}
    .play{width:62px;height:62px;border-radius:50%%;border:none;background:var(--primary);color:#04170b;cursor:pointer;display:grid;place-items:center;box-shadow:0 8px 24px rgba(29,185,84,.35);transition:transform .14s ease}
    .play:hover{transform:scale(1.06)}
    .seek-wrap{width:100%%;display:flex;align-items:center;gap:10px;font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums}
    input[type=range]{flex:1;accent-color:var(--primary);cursor:pointer}
  </style>
</head>
<body>
  <div class="card">
    <span class="badge">%s</span>
    <img class="art" src="/api/share/%s/cover" onerror="this.src='/icon.png'" alt="Cover" />
    <h1>%s</h1>
    <p class="artist">%s</p>
    <p class="album">%s</p>
    <div class="controls">
      <button id="play" class="play" aria-label="Play/Pause">
        <svg id="ico" width="24" height="24" viewBox="0 0 24 24" fill="currentColor"><polygon points="8,5 19,12 8,19"/></svg>
      </button>
      <div class="seek-wrap">
        <span id="cur">0:00</span>
        <input id="seek" type="range" min="0" max="100" value="0" />
        <span id="dur">0:00</span>
      </div>
    </div>
    <audio id="aud" preload="metadata" src="/api/share/%s/stream"></audio>
  </div>
  <script>
    const a=document.getElementById("aud"),p=document.getElementById("play"),ico=document.getElementById("ico"),s=document.getElementById("seek"),c=document.getElementById("cur"),d=document.getElementById("dur");
    const fmt=t=>!Number.isFinite(t)||t<=0?"0:00":Math.floor(t/60)+":"+String(Math.floor(t%%60)).padStart(2,"0");
    p.onclick=()=>a.paused?a.play():a.pause();
    a.onplay=()=>ico.innerHTML='<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>';
    a.onpause=()=>ico.innerHTML='<polygon points="8,5 19,12 8,19"/>';
    a.ontimeupdate=()=>{c.textContent=fmt(a.currentTime);d.textContent=fmt(a.duration);if(a.duration>0)s.value=(a.currentTime/a.duration)*100;};
    s.oninput=()=>{if(a.duration>0)a.currentTime=(s.value/100)*a.duration;};
  </script>
</body>
</html>`, safeTitle, safeArtist, safeServerName, safeID, safeTitle, safeArtist, safeAlbum, safeID)

	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write([]byte(page))
}

func (h *Handler) handlePublicShareStream(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	trackJSON, srvTrackID, found, err := h.store.GetSharedTrack(r.Context(), id)
	if err != nil || !found {
		writeError(w, http.StatusNotFound, "Shared track not found")
		return
	}
	if srvTrackID != "" {
		if track, err := h.store.GetTrack(r.Context(), srvTrackID); err == nil && track != nil {
			if filePath, err := h.cfg.ResolveTrackPath(track.Source, track.FileName); err == nil {
				if f, err := os.Open(filePath); err == nil {
					defer f.Close()
					if info, err := f.Stat(); err == nil {
						w.Header().Set("Content-Type", track.MimeType)
						http.ServeContent(w, r, filepath.Base(filePath), info.ModTime(), f)
						return
					}
				}
			}
		}
	}

	var tr struct {
		Title      string `json:"title"`
		Artist     string `json:"artist"`
		YouTubeURL string `json:"youtube_url"`
	}
	_ = json.Unmarshal([]byte(trackJSON), &tr)
	videoURL := strings.TrimSpace(tr.YouTubeURL)
	if videoURL == "" {
		foundURL, err := youtube.SearchFirstVideoURL(r.Context(), strings.TrimSpace(tr.Artist+" - "+tr.Title+" audio"))
		if err != nil {
			writeError(w, http.StatusNotFound, "Audio unavailable")
			return
		}
		videoURL = foundURL
	}
	resolved, err := youtube.ResolveAudioStream(r.Context(), videoURL)
	if err != nil || resolved.StreamURL == "" {
		writeError(w, http.StatusBadGateway, "Failed to resolve audio")
		return
	}
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, resolved.StreamURL, nil)
	if err != nil {
		writeError(w, http.StatusBadGateway, "Failed to stream audio")
		return
	}
	if rng := r.Header.Get("Range"); rng != "" {
		req.Header.Set("Range", rng)
	}
	resp, err := (&http.Client{Timeout: 0}).Do(req)
	if err != nil {
		writeError(w, http.StatusBadGateway, "Failed to stream audio")
		return
	}
	defer resp.Body.Close()
	for _, hdr := range []string{"Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"} {
		if val := resp.Header.Get(hdr); val != "" {
			w.Header().Set(hdr, val)
		}
	}
	w.WriteHeader(resp.StatusCode)
	_, _ = io.Copy(w, resp.Body)
}

func (h *Handler) handlePublicShareCover(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	trackJSON, srvTrackID, found, err := h.store.GetSharedTrack(r.Context(), id)
	if err != nil || !found {
		http.NotFound(w, r)
		return
	}
	if srvTrackID != "" {
		if track, err := h.store.GetTrack(r.Context(), srvTrackID); err == nil && track != nil && track.CoverFile != nil && *track.CoverFile != "" {
			coverPath := filepath.Join(h.cfg.CoversDir(), filepath.Base(*track.CoverFile))
			if _, statErr := os.Stat(coverPath); statErr == nil {
				http.ServeFile(w, r, coverPath)
				return
			}
		}
	}
	var tr struct {
		ArtworkURI string `json:"artwork_uri"`
		Artwork2   string `json:"artworkUri"`
	}
	_ = json.Unmarshal([]byte(trackJSON), &tr)
	art := firstNonEmpty(tr.ArtworkURI, tr.Artwork2)
	if strings.HasPrefix(art, "http://") || strings.HasPrefix(art, "https://") {
		http.Redirect(w, r, art, http.StatusFound)
		return
	}
	http.Redirect(w, r, "/icon.png", http.StatusFound)
}
