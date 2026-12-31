# Auris

> 🌐 **Language:** **English (US)** | [Português (BR)](README.pt-BR.md)

**Auris** is a native **Android music player** (Kotlin + Jetpack Compose + Media3) designed to be lightweight, reliable in the background, and work both **100% offline** or paired with an **optional self-hosted Go companion server** (including a full PC Web UI and remote phone playback control).

---

## How Auris Works

Auris separates your music cleanly by source while letting you play everything together:

- **Home & Discovery:**
  - **Catalog Search:** Search artists, albums, and tracks without needing any account.
  - **Link Importer (Spotify, YouTube & YouTube Music):** Paste playlist, album, or track links directly.
    - **YouTube / YouTube Music Playlists** (`youtube.com/playlist?list=...`, `music.youtube.com/playlist?list=...`, or `&list=...`) are paginated automatically (no 100-track cap, no login required for public/unlisted playlists).
    - **Single YouTube / YouTube Music links** can be downloaded directly to your phone or to your Go server.
  - **All Tracks (Unified View):** Combines App Downloads, Local Device audio, Server tracks, and Auris Liked Songs in one place with source/favorites filters.
  - **Auris Liked Songs:** Heart any track inside Auris; favorites work offline and sync across devices when connected to your server.
- **Audio Resolution & Playback:**
  - Priority order: **Local device file** → **App offline download** → **Go server stream** → **On-device YouTube audio resolution** (NewPipeExtractor) with automatic fallback to alternative streams on `HTTP 403`.
  - Background playback with lock-screen, notification, and Bluetooth media controls (`Previous`, `Play/Pause`, `Next`, seekbar) plus synced/sidecar `.lrc` lyrics.
- **Separated Storage:**
  - **App Downloads:** Configurable folder for tracks downloaded inside Auris (with embedded/sidecar cover art and lyrics).
  - **Local Device:** Scan whole storage or specific folders; subfolders automatically appear as local playlists.
- **Optional Go Companion Server + PC Web UI:**
  - **Port `8787`:** REST API for the Android app.
  - **Port `8788`:** PC Web UI with Catalog Discovery, Liked Songs, Spotify links, YouTube downloads (`yt-dlp`), `library/` folder, and Uploads.
  - **Accounts & Sync:** Register/login (`bcrypt` + session tokens; first user becomes `admin`) to sync favorites and saved playlists between PC Web and Android.
  - **Remote Playback Control:** Select your connected Android phone in the PC Web UI bottom bar to play, pause, or skip tracks directly on your phone.
- **In-App Auto-Updater:** Checks GitHub Releases and installs new `.apk` builds directly inside the app.

---

## Recommended Source & Spotify Limits

> **Recommended:** Use **YouTube / YouTube Music** public or unlisted playlists (`youtube.com/playlist?list=...` or `music.youtube.com/playlist?list=...`). They work without any Premium subscription, have **no 100-track limit**, and support full playlist syncing.

- **100-track limit on public Spotify links:** When importing a Spotify playlist by link without official API access, Auris reads Spotify's public embed page (`open.spotify.com/embed/...`), which Spotify itself caps at **100 tracks**.
- **Spotify OAuth / Liked Songs (`HTTP 403`):** Spotify's Developer Dashboard currently requires **Spotify Premium** on the developer account to use the Web API (`/v1/me/tracks`, `/v1/me/playlists`). Free accounts receive `HTTP 403` from Spotify.
- **Workarounds for Spotify / YouTube Liked Songs:**
  1. **Use YouTube / YouTube Music playlists (recommended):** Public or unlisted playlists import completely without limits. For YouTube Music "Liked Songs" (which are private by default), save them into an **Unlisted** playlist and paste its link into Auris.
  2. Split large Spotify playlists into playlists of up to 100 tracks each.
  3. Use **Auris Liked Songs** (heart icon inside Auris), which works offline and syncs with your Go server.

---

## Repository Structure

```text
Auris/
├── android/                  # Native Android app (Kotlin, Jetpack Compose, Material 3, Media3)
├── server/                   # Optional companion server (pure Go, modernc.org/sqlite, ~20 MB Docker)
├── .github/workflows/        # Release pipeline (Android APK + GHCR multi-arch Docker image)
├── docker-compose.yml        # Ready-to-run stack using GHCR image
├── iniciar-servidor.bat      # Windows one-click launcher (starts server on LAN)
└── .env.example              # Server environment variables template
```

---

## Running the Companion Server

### Option 1: Windows One-Click
Double-click [`iniciar-servidor.bat`](iniciar-servidor.bat) in the repo root to start the server across your local network.

### Option 2: Docker (GHCR) & Portainer

```bash
cp .env.example .env
# Edit AURIS_API_TOKEN (optional) and AURIS_SERVER_NAME in .env
docker compose up -d
```

#### Portainer Stack Example (with separate Docker network)

First create an isolated network once (`docker network create auris_net` or in **Portainer → Networks → Add network**), then paste this stack in **Portainer → Stacks → Add stack**:

```yaml
services:
  auris-server:
    image: ghcr.io/thalisonnunes20/auris-server:latest
    container_name: auris-server
    restart: unless-stopped
    ports:
      - "8787:8787"
      - "8788:8788"
    environment:
      AURIS_SERVER_NAME: "Auris Server"
      AURIS_API_TOKEN: "change-me-strong-token"
      AURIS_ALLOW_REGISTRATION: "true"
      AURIS_DATA_DIR: "/data"
      AURIS_LIBRARY_DIR: "/data/library"
      AURIS_BIND_HOST: "0.0.0.0"
      AURIS_PORT: "8787"
      AURIS_WEB_PORT: "8788"
      AURIS_API_DOMAIN: ""
      AURIS_WEB_DOMAIN: ""
      AURIS_YTDLP_COOKIES: "/data/cookies.txt"
      AURIS_MAX_UPLOAD_MB: "100"
    volumes:
      - auris_db:/data/db
      - auris_media:/data/media
      - auris_library:/data/library
    networks:
      - auris_net

volumes:
  auris_db:
  auris_media:
  auris_library:

networks:
  auris_net:
    external: true
```

#### Environment Variables Reference

| Variable | Default | Description |
| :--- | :--- | :--- |
| `AURIS_SERVER_NAME` | `Auris Server` | Display name shown in the Android app and Web UI |
| `AURIS_API_TOKEN` | *(empty)* | Optional static admin/API token. Leave empty for open LAN or user-account-only auth |
| `AURIS_ALLOW_REGISTRATION` | `true` | Enables/disables public account registration on Web/API (`true` / `false`) |
| `AURIS_BIND_HOST` | `0.0.0.0` | Network interface IP to bind (`0.0.0.0` for all interfaces, or a specific LAN/VPN IP) |
| `AURIS_PORT` | `8787` | HTTP API port used by the Android app |
| `AURIS_WEB_PORT` | `8788` | Web UI port (`0` disables the Web UI) |
| `AURIS_API_DOMAIN` | *(empty)* | Optional fixed domain/origin allowed for the API (CORS / reverse proxy) |
| `AURIS_WEB_DOMAIN` | *(empty)* | Optional fixed domain/origin allowed for the Web UI (CORS / reverse proxy) |
| `AURIS_DATA_DIR` | `./data` | Base directory for SQLite DB, covers, and downloaded/uploaded media (`/data` in Docker) |
| `AURIS_LIBRARY_DIR` | `./data/library` | Folder scanned for manual local audio files (`/data/library` in Docker) |
| `AURIS_YTDLP_COOKIES` | *(empty)* | Optional path to `cookies.txt` for `yt-dlp` inside the container |
| `AURIS_MAX_UPLOAD_MB` | `100` | Maximum allowed file size per upload in MB |

- **Android App API:** `http://YOUR_IP:8787` (health check at `/health`)
- **PC Web UI:** `http://YOUR_IP:8788`
- **Server Media Folders:**
  - `./data/library/` → drop `.mp3/.m4a/.flac/.opus/.ogg/.wav/.aac/.webm` files manually (auto-scanned on start or via **Scan**).
  - `./data/media/spotify/` → Spotify-linked uploads.
  - `./data/media/youtube/` → tracks downloaded via YouTube link.
  - `./data/media/uploads/` → tracks uploaded from the app/web.

### Option 3: Local Go Development

```bash
cd server
go test -v ./...
go run ./cmd/auris-server
```

---

## Building the Android App Locally

Requirements: JDK 17+ and Android SDK (API 37, Build Tools 36.0.0).

```bash
cd android
./gradlew assembleDebug
```

On Windows (PowerShell):

```powershell
cd android
.\gradlew.bat assembleDebug
```

The debug APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`.

---

## Automated Releases

Publishing a semantic tag (e.g. `v0.1.0`) triggers [`.github/workflows/release.yml`](.github/workflows/release.yml) to:

1. Build and push the multi-arch (`amd64` / `arm64`) Docker image to `ghcr.io/thalisonnunes20/auris-server`.
2. Build the Android release APK (`auris-<version>.apk`).
3. Create a GitHub Release attaching the `.apk` and `docker-compose.yml`.

> **Optional CI APK Signing:** Configure `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` secrets in your repository. Without them, CI signs the APK with the debug key.

## License

[MIT](LICENSE)
