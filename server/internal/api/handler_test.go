package api

import (
	"bytes"
	"encoding/json"
	"io"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/thalisonnunes20/auris/server/internal/config"
	"github.com/thalisonnunes20/auris/server/internal/db"
	"github.com/thalisonnunes20/auris/server/internal/scanner"
	"github.com/thalisonnunes20/auris/server/internal/web"
)

func setupTestServer(t *testing.T, token string) (*httptest.Server, config.Config) {
	t.Helper()

	dataDir := t.TempDir()
	cfg := config.Config{
		ServerName:        "Test Auris",
		APIToken:          token,
		AllowRegistration: true,
		DataDir:           dataDir,
		LibraryDirPath:    filepath.Join(dataDir, "library"),
		Port:              "8787",
		WebPort:           "8788",
		MaxUploadMB:       10,
		Version:           config.Version,
	}
	if err := cfg.EnsureDirs(); err != nil {
		t.Fatalf("ensure dirs: %v", err)
	}

	store, err := db.Open(cfg.DBPath())
	if err != nil {
		t.Fatalf("open db: %v", err)
	}
	t.Cleanup(func() {
		_ = store.Close()
	})

	ts := httptest.NewServer(web.NewHandler(NewHandler(cfg, store)))
	t.Cleanup(ts.Close)
	return ts, cfg
}

func TestServerEndToEnd(t *testing.T) {
	const token = "secret-token-123"
	ts, cfg := setupTestServer(t, token)
	client := ts.Client()

	// 0. Web UI serves index.html on GET /
	resp, err := client.Get(ts.URL + "/")
	if err != nil {
		t.Fatalf("GET /: %v", err)
	}
	htmlBytes, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK || !strings.Contains(string(htmlBytes), "Auris Web") {
		t.Fatalf("expected 200 Auris Web HTML, got %d", resp.StatusCode)
	}

	// 1. GET /health
	resp, err = client.Get(ts.URL + "/health")
	if err != nil {
		t.Fatalf("GET /health: %v", err)
	}
	var health map[string]any
	_ = json.NewDecoder(resp.Body).Decode(&health)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK || health["auth_required"] != true {
		t.Fatalf("unexpected /health response: %d %+v", resp.StatusCode, health)
	}

	// 2. GET /api/ping auth checks
	req, _ := http.NewRequest(http.MethodGet, ts.URL+"/api/ping", nil)
	resp, _ = client.Do(req)
	resp.Body.Close()
	if resp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected 401 without token, got %d", resp.StatusCode)
	}

	// 3. Upload into dedicated uploads/ folder
	audioBytes := []byte("0123456789ABCDEF-fake-mp3-payload")
	var body bytes.Buffer
	mw := multipart.NewWriter(&body)
	fw, _ := mw.CreateFormFile("file", "Daft Punk - Instant Crush.mp3")
	_, _ = fw.Write(audioBytes)
	_ = mw.WriteField("spotify_id", "spotify_abc123")
	_ = mw.WriteField("source", "spotify")
	_ = mw.Close()

	req, _ = http.NewRequest(http.MethodPost, ts.URL+"/api/tracks/upload", &body)
	req.Header.Set("Content-Type", mw.FormDataContentType())
	req.Header.Set("X-API-Key", token)
	resp, err = client.Do(req)
	if err != nil {
		t.Fatalf("POST upload: %v", err)
	}
	var uploaded db.Track
	_ = json.NewDecoder(resp.Body).Decode(&uploaded)
	resp.Body.Close()
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("expected 201 on upload, got %d", resp.StatusCode)
	}
	if !strings.HasPrefix(uploaded.FileName, "spotify/") {
		t.Fatalf("expected file stored in spotify/ subfolder, got %q", uploaded.FileName)
	}

	// 4. Filter by ?source=spotify and ?spotify_id=
	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/tracks?source=spotify&spotify_id=spotify_abc123", nil)
	req.Header.Set("X-API-Key", token)
	resp, _ = client.Do(req)
	var tracks []db.Track
	_ = json.NewDecoder(resp.Body).Decode(&tracks)
	resp.Body.Close()
	if len(tracks) != 1 || tracks[0].ID != uploaded.ID {
		t.Fatalf("expected 1 spotify track, got %+v", tracks)
	}

	// 5. Stream Range 206
	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/tracks/"+uploaded.ID+"/stream?token="+token, nil)
	req.Header.Set("Range", "bytes=0-3")
	resp, _ = client.Do(req)
	rangeData, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != http.StatusPartialContent || string(rangeData) != "0123" {
		t.Fatalf("expected 206 '0123', got %d %q", resp.StatusCode, rangeData)
	}

	// 6. Drop-in library/ folder scanning (including nested subfolder) + prune on removal
	rockDir := filepath.Join(cfg.LibraryDir(), "Rock")
	if err := os.MkdirAll(rockDir, 0o755); err != nil {
		t.Fatalf("mkdir rock: %v", err)
	}
	dropFile := filepath.Join(rockDir, "Queen - Bohemian.mp3")
	if err := os.WriteFile(dropFile, []byte("FAKE-LIB-AUDIO"), 0o644); err != nil {
		t.Fatalf("write drop file: %v", err)
	}

	req, _ = http.NewRequest(http.MethodPost, ts.URL+"/api/scan", nil)
	req.Header.Set("X-API-Key", token)
	resp, err = client.Do(req)
	if err != nil {
		t.Fatalf("POST /api/scan: %v", err)
	}
	var scanRes scanner.ScanResult
	_ = json.NewDecoder(resp.Body).Decode(&scanRes)
	resp.Body.Close()
	if scanRes.Added != 1 || scanRes.Total != 1 {
		t.Fatalf("unexpected scan result: %+v", scanRes)
	}

	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/tracks?source=library", nil)
	req.Header.Set("X-API-Key", token)
	resp, _ = client.Do(req)
	var libTracks []db.Track
	_ = json.NewDecoder(resp.Body).Decode(&libTracks)
	resp.Body.Close()
	if len(libTracks) != 1 || libTracks[0].Artist != "Queen" || libTracks[0].Title != "Bohemian" {
		t.Fatalf("unexpected library tracks: %+v", libTracks)
	}

	// Stream library track
	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/tracks/"+libTracks[0].ID+"/stream?token="+token, nil)
	resp, _ = client.Do(req)
	libBytes, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK || string(libBytes) != "FAKE-LIB-AUDIO" {
		t.Fatalf("unexpected library stream: %d %q", resp.StatusCode, libBytes)
	}

	// Remove from disk and rescan -> prunes DB entry
	_ = os.Remove(dropFile)
	req, _ = http.NewRequest(http.MethodPost, ts.URL+"/api/scan", nil)
	req.Header.Set("X-API-Key", token)
	resp, _ = client.Do(req)
	_ = json.NewDecoder(resp.Body).Decode(&scanRes)
	resp.Body.Close()
	if scanRes.Removed != 1 || scanRes.Total != 0 {
		t.Fatalf("expected prune on rescan, got %+v", scanRes)
	}

	// 7. Delete uploaded track removes file on disk
	storedPath, _ := cfg.ResolveTrackPath(uploaded.Source, uploaded.FileName)
	req, _ = http.NewRequest(http.MethodDelete, ts.URL+"/api/tracks/"+uploaded.ID, nil)
	req.Header.Set("X-API-Key", token)
	resp, _ = client.Do(req)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 on delete, got %d", resp.StatusCode)
	}
	if _, err := os.Stat(storedPath); !os.IsNotExist(err) {
		t.Fatalf("expected uploaded audio removed, err=%v", err)
	}
}

func TestAuthSyncAndRemote(t *testing.T) {
	ts, _ := setupTestServer(t, "")
	client := ts.Client()

	// 1. Register first user -> becomes admin
	regBody := strings.NewReader(`{"username":"thalison","password":"secret123"}`)
	resp, err := client.Post(ts.URL+"/api/auth/register", "application/json", regBody)
	if err != nil {
		t.Fatalf("register: %v", err)
	}
	var regRes struct {
		Token string `json:"token"`
		User  struct {
			Username string `json:"username"`
			Role     string `json:"role"`
		} `json:"user"`
	}
	_ = json.NewDecoder(resp.Body).Decode(&regRes)
	resp.Body.Close()
	if resp.StatusCode != http.StatusCreated || regRes.Token == "" || regRes.User.Role != "admin" {
		t.Fatalf("unexpected register response: %d %+v", resp.StatusCode, regRes)
	}

	// 2. Protected route now requires session even without APIToken
	resp, err = client.Get(ts.URL + "/api/sync/library")
	if err != nil {
		t.Fatalf("unauth sync: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected 401 when user exists without session, got %d", resp.StatusCode)
	}

	// 3. Login with credentials
	loginBody := strings.NewReader(`{"username":"thalison","password":"secret123"}`)
	resp, err = client.Post(ts.URL+"/api/auth/login", "application/json", loginBody)
	if err != nil {
		t.Fatalf("login: %v", err)
	}
	var loginRes struct {
		Token string `json:"token"`
	}
	_ = json.NewDecoder(resp.Body).Decode(&loginRes)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK || loginRes.Token == "" {
		t.Fatalf("unexpected login response: %d %+v", resp.StatusCode, loginRes)
	}
	sessionToken := loginRes.Token

	// 4. Toggle favorite and pull sync library
	favReq, _ := http.NewRequest(
		http.MethodPost,
		ts.URL+"/api/sync/favorites/toggle",
		strings.NewReader(`{"track_id":"sp_1","track":{"id":"sp_1","title":"Keraunos","artist":"PlayaPhonk"}}`),
	)
	favReq.Header.Set("Content-Type", "application/json")
	favReq.Header.Set("X-Session-Token", sessionToken)
	resp, err = client.Do(favReq)
	if err != nil {
		t.Fatalf("toggle fav: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 toggle fav, got %d", resp.StatusCode)
	}

	syncReq, _ := http.NewRequest(http.MethodGet, ts.URL+"/api/sync/library", nil)
	syncReq.Header.Set("X-Session-Token", sessionToken)
	resp, err = client.Do(syncReq)
	if err != nil {
		t.Fatalf("sync library: %v", err)
	}
	var syncRes struct {
		Favorites []json.RawMessage `json:"favorites"`
	}
	_ = json.NewDecoder(resp.Body).Decode(&syncRes)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK || len(syncRes.Favorites) != 1 {
		t.Fatalf("expected 1 synced favorite, got %d %+v", resp.StatusCode, syncRes)
	}

	// 5. Remote heartbeat + enqueue command + receive command
	hbReq, _ := http.NewRequest(
		http.MethodPost,
		ts.URL+"/api/remote/heartbeat",
		strings.NewReader(`{"device_id":"phone-1","device_name":"Poco X6 Pro","is_playing":false}`),
	)
	hbReq.Header.Set("Content-Type", "application/json")
	hbReq.Header.Set("X-Session-Token", sessionToken)
	resp, _ = client.Do(hbReq)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 heartbeat, got %d", resp.StatusCode)
	}

	cmdReq, _ := http.NewRequest(
		http.MethodPost,
		ts.URL+"/api/remote/command",
		strings.NewReader(`{"device_id":"phone-1","action":"play_queue","tracks":[{"id":"sp_1","title":"Keraunos","artist":"PlayaPhonk"}],"start_index":0}`),
	)
	cmdReq.Header.Set("Content-Type", "application/json")
	cmdReq.Header.Set("X-Session-Token", sessionToken)
	resp, _ = client.Do(cmdReq)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 remote command, got %d", resp.StatusCode)
	}

	hbReq2, _ := http.NewRequest(
		http.MethodPost,
		ts.URL+"/api/remote/heartbeat",
		strings.NewReader(`{"device_id":"phone-1","device_name":"Poco X6 Pro","is_playing":false}`),
	)
	hbReq2.Header.Set("Content-Type", "application/json")
	hbReq2.Header.Set("X-Session-Token", sessionToken)
	resp, _ = client.Do(hbReq2)
	var hbRes struct {
		Commands []struct {
			Action string `json:"action"`
		} `json:"commands"`
	}
	_ = json.NewDecoder(resp.Body).Decode(&hbRes)
	resp.Body.Close()
	if len(hbRes.Commands) != 1 || hbRes.Commands[0].Action != "play_queue" {
		t.Fatalf("expected play_queue command on heartbeat, got %+v", hbRes)
	}
}

func TestSecurityRateLimitAndImportFile(t *testing.T) {
	ts, _ := setupTestServer(t, "")
	client := ts.Client()

	// Register admin user
	resp, err := client.Post(
		ts.URL+"/api/auth/register",
		"application/json",
		strings.NewReader(`{"username":"admin","password":"correct-password"}`),
	)
	if err != nil {
		t.Fatalf("register: %v", err)
	}
	var reg struct {
		Token string `json:"token"`
	}
	_ = json.NewDecoder(resp.Body).Decode(&reg)
	resp.Body.Close()
	if resp.Header.Get("X-Content-Type-Options") != "nosniff" || resp.Header.Get("X-Frame-Options") != "DENY" {
		t.Fatalf("expected security headers, got nosniff=%q frame=%q",
			resp.Header.Get("X-Content-Type-Options"), resp.Header.Get("X-Frame-Options"))
	}

	// 5 failed logins -> 6th attempt must be rate-limited (429)
	for i := 0; i < 5; i++ {
		r, _ := client.Post(
			ts.URL+"/api/auth/login",
			"application/json",
			strings.NewReader(`{"username":"admin","password":"wrong"}`),
		)
		r.Body.Close()
		if r.StatusCode != http.StatusUnauthorized {
			t.Fatalf("attempt %d: expected 401, got %d", i+1, r.StatusCode)
		}
	}
	blocked, _ := client.Post(
		ts.URL+"/api/auth/login",
		"application/json",
		strings.NewReader(`{"username":"admin","password":"correct-password"}`),
	)
	blocked.Body.Close()
	if blocked.StatusCode != http.StatusTooManyRequests || blocked.Header.Get("Retry-After") == "" {
		t.Fatalf("expected 429 with Retry-After, got %d", blocked.StatusCode)
	}

	// Reject non-HTTP URL scheme in /api/youtube/resolve
	badReq, _ := http.NewRequest(
		http.MethodPost,
		ts.URL+"/api/youtube/resolve",
		strings.NewReader(`{"url":"file:///etc/passwd"}`),
	)
	badReq.Header.Set("Content-Type", "application/json")
	badReq.Header.Set("X-Session-Token", reg.Token)
	badResp, _ := client.Do(badReq)
	badResp.Body.Close()
	if badResp.StatusCode != http.StatusBadRequest {
		t.Fatalf("expected 400 for file:// URL, got %d", badResp.StatusCode)
	}

	// Import yt-dlp JSON playlist
	var body bytes.Buffer
	mw := multipart.NewWriter(&body)
	fw, _ := mw.CreateFormFile("file", "curtidas.json")
	_, _ = fw.Write([]byte(`{"title":"Liked Music","entries":[{"id":"abc12345678","title":"Song A","channel":"Artist A","duration":120}]}`))
	_ = mw.Close()

	impReq, _ := http.NewRequest(http.MethodPost, ts.URL+"/api/sync/playlists/import-file", &body)
	impReq.Header.Set("Content-Type", mw.FormDataContentType())
	impReq.Header.Set("X-Session-Token", reg.Token)
	impResp, err := client.Do(impReq)
	if err != nil {
		t.Fatalf("import-file: %v", err)
	}
	var impRes struct {
		Name       string `json:"name"`
		TrackCount int    `json:"track_count"`
	}
	_ = json.NewDecoder(impResp.Body).Decode(&impRes)
	impResp.Body.Close()
	if impResp.StatusCode != http.StatusCreated || impRes.TrackCount != 1 || impRes.Name != "Liked Music" {
		t.Fatalf("unexpected import-file response: %d %+v", impResp.StatusCode, impRes)
	}
}

func TestAdminSettingsAndUserManagement(t *testing.T) {
	const adminTok = "root-admin-token"
	ts, _ := setupTestServer(t, adminTok)
	client := ts.Client()

	// Disable public registration via admin settings
	req, _ := http.NewRequest(http.MethodPost, ts.URL+"/api/admin/settings", strings.NewReader(`{"allow_registration":false}`))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-API-Key", adminTok)
	resp, err := client.Do(req)
	if err != nil {
		t.Fatalf("POST /api/admin/settings: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 on admin settings, got %d", resp.StatusCode)
	}

	// Public registration must now fail with 403
	regResp, err := client.Post(ts.URL+"/api/auth/register", "application/json", strings.NewReader(`{"username":"bob","password":"secret"}`))
	if err != nil {
		t.Fatalf("POST /api/auth/register: %v", err)
	}
	regResp.Body.Close()
	if regResp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 when registration disabled, got %d", regResp.StatusCode)
	}

	// Admin creates user bob directly
	cReq, _ := http.NewRequest(http.MethodPost, ts.URL+"/api/admin/users", strings.NewReader(`{"username":"bob","password":"secret","role":"user"}`))
	cReq.Header.Set("Content-Type", "application/json")
	cReq.Header.Set("X-API-Key", adminTok)
	cResp, err := client.Do(cReq)
	if err != nil {
		t.Fatalf("POST /api/admin/users: %v", err)
	}
	var created db.User
	_ = json.NewDecoder(cResp.Body).Decode(&created)
	cResp.Body.Close()
	if cResp.StatusCode != http.StatusCreated || created.Username != "bob" {
		t.Fatalf("unexpected admin create user: %d %+v", cResp.StatusCode, created)
	}

	// Delete user bob
	dReq, _ := http.NewRequest(http.MethodDelete, ts.URL+"/api/admin/users/"+created.ID, nil)
	dReq.Header.Set("X-API-Key", adminTok)
	dResp, err := client.Do(dReq)
	if err != nil {
		t.Fatalf("DELETE /api/admin/users: %v", err)
	}
	dResp.Body.Close()
	if dResp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 deleting user, got %d", dResp.StatusCode)
	}
}
