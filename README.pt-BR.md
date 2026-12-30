# Auris

> 🌐 **Idioma:** [English (US)](README.md) | **Português (BR)**

**Auris** é um player de música **nativo para Android** (Kotlin + Jetpack Compose + Media3) feito para ser leve, rodar bem em segundo plano e funcionar tanto **100% offline** quanto integrado a um **servidor próprio opcional em Go** (com interface Web completa para PC e controle remoto do celular).

---

## Como o Auris Funciona

O Auris mantém suas fontes organizadas separadamente, mas permite tocar tudo junto quando quiser:

- **Início & Descoberta:**
  - **Busca no Catálogo:** Pesquise artistas, álbuns e músicas sem precisar de nenhuma conta.
  - **Importação por Link (Spotify, YouTube & YouTube Music):** Cole links de playlists, álbuns ou faixas.
    - **Playlists do YouTube / YouTube Music** (`youtube.com/playlist?list=...`, `music.youtube.com/playlist?list=...` ou `&list=...`) são paginadas automaticamente (sem limite de 100 músicas e sem precisar de login para playlists públicas ou não listadas).
    - **Links avulsos do YouTube / YouTube Music** podem ser baixados direto para o celular ou para o seu servidor Go.
  - **Todas as Músicas (Visão Unificada):** Junta músicas baixadas pelo app, arquivos locais do celular, faixas do servidor e suas Músicas Curtidas no Auris, com filtros por origem e favoritas.
  - **Músicas Curtidas no Auris:** Curta qualquer faixa dentro do app; funciona offline e sincroniza com o servidor quando conectado.
- **Resolução de Áudio e Reprodução:**
  - Prioridade inteligente: **Arquivo local no celular** → **Download offline do app** → **Stream do servidor Go** → **Resolução via YouTube no próprio aparelho** (NewPipeExtractor) com troca automática para outro stream em caso de `HTTP 403`.
  - Reprodução em segundo plano com controles na notificação, tela de bloqueio e fones Bluetooth (`Anterior`, `Play/Pause`, `Próxima`, barra de tempo) além de letras `.lrc`.
- **Pastas Separadas no Aparelho:**
  - **Baixadas pelo App:** Pasta configurável para downloads feitos pelo Auris (com capa e letra).
  - **Músicas Locais:** Escaneia o armazenamento inteiro ou pastas escolhidas; subpastas viram playlists locais automaticamente.
- **Servidor Companion em Go + Interface Web para PC (Opcional):**
  - **Porta `8787`:** API REST para o app Android.
  - **Porta `8788`:** Interface Web para PC com Descoberta no Catálogo, Músicas Curtidas, Links do Spotify, Downloads do YouTube (`yt-dlp`), pasta `library/` e Uploads.
  - **Contas e Sincronização:** Cadastro/login (`bcrypt` + tokens de sessão; o primeiro usuário criado vira `admin`) para sincronizar curtidas e playlists entre o PC e o celular.
  - **Controle Remoto do Celular pelo PC:** Escolha seu celular conectado na barra inferior da interface Web para dar play, pausar ou trocar de faixa direto no celular.
- **Auto-atualização:** Verifica novas versões no GitHub Releases e instala o `.apk` dentro do próprio app.

---

## Fonte Recomendada e Limites do Spotify

> **Recomendado:** Use playlists públicas ou não listadas do **YouTube / YouTube Music** (`youtube.com/playlist?list=...` ou `music.youtube.com/playlist?list=...`). Elas funcionam melhor no Auris porque não exigem assinatura Premium, **não têm limite de 100 músicas** e sincronizam todas as faixas completas.

- **Limite de 100 músicas em links públicos do Spotify:** Ao importar uma playlist do Spotify por link sem acesso à API oficial, o Auris lê a página pública de embed (`open.spotify.com/embed/...`), que o próprio Spotify limita a no máximo **100 faixas**.
- **Spotify OAuth / Músicas Curtidas (`HTTP 403`):** Atualmente o Spotify Developer Dashboard exige **Spotify Premium** na conta desenvolvedora para acessar a Web API (`/v1/me/tracks`, `/v1/me/playlists`). Contas gratuitas recebem `HTTP 403` do Spotify.
- **Como contornar:**
  1. **Usar playlists do YouTube / YouTube Music (recomendado):** Playlists públicas ou não listadas importam por completo sem limite. Para suas "Músicas com Gostei" do YouTube Music (que são privadas por padrão), salve-as em uma playlist **Não listada** e cole o link no Auris.
  2. Dividir playlists grandes do Spotify em playlists de até 100 músicas.
  3. Usar as **Músicas Curtidas do Auris** (ícone ❤️ dentro do app), que funcionam offline e sincronizam com seu servidor Go.

---

## Estrutura do Repositório

```text
Auris/
├── android/                  # App Android nativo (Kotlin, Jetpack Compose, Material 3, Media3)
├── server/                   # Servidor companion opcional (Go puro, SQLite sem CGO, ~20 MB Docker)
├── .github/workflows/        # Pipeline de release (APK + imagem Docker no GHCR)
├── docker-compose.yml        # Stack pronta usando imagem do GHCR
├── iniciar-servidor.bat      # Atalho no Windows para subir o servidor na rede local
└── .env.example              # Modelo de variáveis do servidor
```

---

## Subindo o Servidor

### Opção 1: Atalho no Windows
Dê dois cliques em [`iniciar-servidor.bat`](iniciar-servidor.bat) na raiz do projeto para iniciar na sua rede local.

### Opção 2: Docker (GHCR)

```bash
cp .env.example .env
# Edite AURIS_API_TOKEN (opcional) e AURIS_SERVER_NAME em .env
docker compose up -d
```

- **API (app Android):** `http://SEU_IP:8787` (health em `/health`)
- **Interface Web (PC):** `http://SEU_IP:8788`
- **Pastas separadas:**
  - `./data/library/` → arquivos `.mp3/.m4a/.flac/.opus/.ogg/.wav/.aac/.webm` colocados manualmente.
  - `./data/media/spotify/` → músicas salvas do Spotify.
  - `./data/media/youtube/` → músicas baixadas por link do YouTube.
  - `./data/media/uploads/` → músicas enviadas pelo app/navegador.

### Opção 3: Desenvolvimento Local em Go

```bash
cd server
go test -v ./...
go run ./cmd/auris-server
```

---

## Compilando o App Android Localmente

Requisitos: JDK 17+ e Android SDK (API 37, Build Tools 36.0.0).

```bash
cd android
./gradlew assembleDebug
```

No Windows (PowerShell):

```powershell
cd android
.\gradlew.bat assembleDebug
```

O APK de debug é gerado em `android/app/build/outputs/apk/debug/app-debug.apk`.

---

## Releases Automáticas

Ao publicar uma tag semântica (ex.: `v0.1.0`), a GitHub Action [`.github/workflows/release.yml`](.github/workflows/release.yml):

1. Compila e publica a imagem multi-arch (`amd64` / `arm64`) em `ghcr.io/thalisonnunes20/auris-server`.
2. Compila o APK release do Android (`auris-<versao>.apk`).
3. Cria a GitHub Release anexando o `.apk` e o `docker-compose.yml`.

> **Assinatura opcional do APK no CI:** configure os secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` e `ANDROID_KEY_PASSWORD` no repositório. Sem eles, o workflow gera o APK assinado com a chave de debug.

## Licença

[MIT](LICENSE)
