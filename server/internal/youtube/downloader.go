package youtube

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"

	yt "github.com/kkdai/youtube/v2"
)

type DownloadedAudio struct {
	Title      string
	Artist     string
	DurationMs int64
	FileName   string
	MimeType   string
	FileSize   int64
}

var (
	videoIDRegex = regexp.MustCompile(`"videoId":"([A-Za-z0-9_-]{11})"`)
	httpClient   = &http.Client{Timeout: 25 * time.Second}
)

func IsYouTubeURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return false
	}
	host := strings.ToLower(u.Hostname())
	return host == "youtu.be" ||
		host == "youtube.com" ||
		strings.HasSuffix(host, ".youtube.com")
}

func SearchFirstVideoURL(ctx context.Context, query string) (string, error) {
	if items, err := SearchVideos(ctx, query, 8); err == nil && len(items) > 0 {
		qLower := strings.ToLower(strings.TrimSpace(query))
		unwanted := []string{
			"slowed", "reverb", "sped up", "speed up", "nightcore",
			"remix", "live", "ao vivo", "cover", "karaoke",
			"reaction", "react", "8d", "bass boosted", "instrumental",
			"1 hour", "1 hora", "full album", "playlist", "mashup",
		}
		bestIdx := 0
		bestScore := -9999
		for i, it := range items {
			score := 0
			titleLower := strings.ToLower(it.Title)
			artLower := strings.ToLower(it.Artist)
			if strings.Contains(artLower, "topic") || strings.Contains(artLower, "vevo") {
				score += 20
			}
			if strings.Contains(titleLower, "official audio") || strings.Contains(titleLower, "official") {
				score += 10
			}
			if it.DurationMs > 900*1000 {
				score -= 60
			}
			for _, tag := range unwanted {
				if strings.Contains(titleLower, tag) && !strings.Contains(qLower, tag) {
					score -= 45
				}
			}
			// Prefer earlier search rank slightly on ties
			score -= i * 2
			if score > bestScore {
				bestScore = score
				bestIdx = i
			}
		}
		if items[bestIdx].YouTubeURL != "" {
			return items[bestIdx].YouTubeURL, nil
		}
	}

	searchURL := "https://www.youtube.com/results?search_query=" + url.QueryEscape(strings.TrimSpace(query))
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, searchURL, nil)
	if err != nil {
		return "", err
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
	req.Header.Set("Accept-Language", "en-US,en;q=0.9")

	resp, err := httpClient.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return "", err
	}

	match := videoIDRegex.FindSubmatch(body)
	if len(match) < 2 {
		return "", fmt.Errorf("nenhum vídeo encontrado para %q", query)
	}
	return "https://www.youtube.com/watch?v=" + string(match[1]), nil
}

// DownloadAudio downloads the best audio stream for a YouTube URL into destDir/<fileID>.<ext>.
// It uses pure-Go kkdai/youtube/v2 first and falls back to yt-dlp if installed in PATH.
func DownloadAudio(ctx context.Context, rawURL, destDir, fileID string) (*DownloadedAudio, error) {
	cleanURL := strings.TrimSpace(rawURL)
	if !IsYouTubeURL(cleanURL) {
		return nil, errors.New("link inválido: informe uma URL do YouTube (youtube.com ou youtu.be)")
	}
	if err := os.MkdirAll(destDir, 0o755); err != nil {
		return nil, err
	}

	res, err := downloadWithLibrary(ctx, cleanURL, destDir, fileID)
	if err == nil {
		return res, nil
	}

	if ytdlpPath, lookErr := exec.LookPath("yt-dlp"); lookErr == nil {
		if fallbackRes, fbErr := downloadWithYtDlp(ctx, ytdlpPath, cleanURL, destDir, fileID); fbErr == nil {
			return fallbackRes, nil
		} else {
			return nil, fmt.Errorf("falha ao baixar do YouTube (%v; fallback yt-dlp: %v)", err, fbErr)
		}
	}
	return nil, fmt.Errorf("falha ao baixar do YouTube: %w", err)
}

func downloadWithLibrary(ctx context.Context, videoURL, destDir, fileID string) (*DownloadedAudio, error) {
	client := yt.Client{}
	video, err := client.GetVideoContext(ctx, videoURL)
	if err != nil {
		return nil, err
	}

	formats := video.Formats.Type("audio")
	if len(formats) == 0 {
		formats = video.Formats.WithAudioChannels()
	}
	if len(formats) == 0 {
		return nil, errors.New("nenhum stream de áudio disponível")
	}

	sort.SliceStable(formats, func(i, j int) bool {
		pi := audioFormatPriority(formats[i].MimeType)
		pj := audioFormatPriority(formats[j].MimeType)
		if pi != pj {
			return pi > pj
		}
		return formats[i].Bitrate > formats[j].Bitrate
	})

	best := &formats[0]
	ext, mimeType := extAndMimeFromFormat(best.MimeType)

	stream, _, err := client.GetStreamContext(ctx, video, best)
	if err != nil {
		return nil, err
	}
	defer stream.Close()

	fileName := fileID + ext
	destPath := filepath.Join(destDir, fileName)
	out, err := os.Create(destPath)
	if err != nil {
		return nil, err
	}

	written, err := io.Copy(out, stream)
	closeErr := out.Close()
	if err != nil || closeErr != nil || written == 0 {
		_ = os.Remove(destPath)
		if err != nil {
			return nil, err
		}
		if closeErr != nil {
			return nil, closeErr
		}
		return nil, errors.New("arquivo de áudio vazio")
	}

	artist := strings.TrimSpace(strings.TrimSuffix(video.Author, " - Topic"))
	if artist == "" {
		artist = "YouTube"
	}

	return &DownloadedAudio{
		Title:      strings.TrimSpace(video.Title),
		Artist:     artist,
		DurationMs: video.Duration.Milliseconds(),
		FileName:   fileName,
		MimeType:   mimeType,
		FileSize:   written,
	}, nil
}

type ytdlpMeta struct {
	Title    string  `json:"title"`
	Uploader string  `json:"uploader"`
	Duration float64 `json:"duration"`
	Ext      string  `json:"ext"`
	Filename string  `json:"_filename"`
}

func downloadWithYtDlp(ctx context.Context, bin, videoURL, destDir, fileID string) (*DownloadedAudio, error) {
	outTmpl := filepath.Join(destDir, fileID+".%(ext)s")
	args := []string{"--no-playlist"}
	args = append(args, ytdlpCookiesArgs()...)
	args = append(args, "-f", "bestaudio[ext=m4a]/bestaudio", "-o", outTmpl, "--print-json", "--", videoURL)
	cmd := exec.CommandContext(ctx, bin, args...)
	output, err := cmd.Output()
	if err != nil {
		return nil, err
	}

	var meta ytdlpMeta
	if err := json.Unmarshal(output, &meta); err != nil {
		return nil, err
	}

	targetPath := meta.Filename
	if targetPath == "" && meta.Ext != "" {
		targetPath = filepath.Join(destDir, fileID+"."+meta.Ext)
	}
	info, err := os.Stat(targetPath)
	if err != nil {
		return nil, err
	}
	ext := strings.ToLower(filepath.Ext(targetPath))
	_, mimeType := extAndMimeFromExt(ext)
	artist := strings.TrimSpace(strings.TrimSuffix(meta.Uploader, " - Topic"))
	if artist == "" {
		artist = "YouTube"
	}
	return &DownloadedAudio{
		Title:      strings.TrimSpace(meta.Title),
		Artist:     artist,
		DurationMs: int64(meta.Duration * 1000),
		FileName:   filepath.Base(targetPath),
		MimeType:   mimeType,
		FileSize:   info.Size(),
	}, nil
}

func audioFormatPriority(mimeType string) int {
	lower := strings.ToLower(mimeType)
	switch {
	case strings.Contains(lower, "audio/mp4"):
		return 3
	case strings.Contains(lower, "audio/webm"):
		return 2
	default:
		return 1
	}
}

func extAndMimeFromFormat(mimeType string) (ext, cleanMime string) {
	lower := strings.ToLower(mimeType)
	switch {
	case strings.Contains(lower, "audio/mp4"):
		return ".m4a", "audio/mp4"
	case strings.Contains(lower, "audio/webm"):
		return ".webm", "audio/webm"
	case strings.Contains(lower, "audio/ogg"):
		return ".ogg", "audio/ogg"
	case strings.Contains(lower, "audio/mpeg"):
		return ".mp3", "audio/mpeg"
	default:
		return ".m4a", "audio/mp4"
	}
}

type ResolvedStream struct {
	StreamURL      string `json:"stream_url"`
	VideoStreamURL string `json:"video_stream_url,omitempty"`
	Title          string `json:"title"`
	Artist         string `json:"artist"`
	DurationMs     int64  `json:"duration_ms"`
	ThumbnailURL   string `json:"thumbnail_url,omitempty"`
}

type SearchResultItem struct {
	ID           string `json:"id"`
	Title        string `json:"title"`
	Artist       string `json:"artist"`
	DurationMs   int64  `json:"duration_ms"`
	ArtworkURI   string `json:"artwork_uri,omitempty"`
	YouTubeURL   string `json:"youtube_url"`
}

func ytdlpCookiesArgs() []string {
	candidates := []string{
		strings.TrimSpace(os.Getenv("AURIS_YTDLP_COOKIES")),
		filepath.Join("data", "cookies.txt"),
		"cookies.txt",
	}
	for _, p := range candidates {
		if p == "" {
			continue
		}
		if st, err := os.Stat(p); err == nil && !st.IsDir() {
			return []string{"--cookies", p}
		}
	}
	return nil
}

func ResolveAudioStream(ctx context.Context, videoURL string) (*ResolvedStream, error) {
	if ytdlpPath, err := exec.LookPath("yt-dlp"); err == nil {
		args := []string{"--no-playlist", "--no-warnings"}
		args = append(args, ytdlpCookiesArgs()...)
		args = append(args, "-j", "-f", "bestaudio/best", "--", videoURL)
		cmd := exec.CommandContext(ctx, ytdlpPath, args...)
		if out, err := cmd.Output(); err == nil {
			var meta struct {
				URL       string  `json:"url"`
				Title     string  `json:"title"`
				Uploader  string  `json:"uploader"`
				Channel   string  `json:"channel"`
				Duration  float64 `json:"duration"`
				Thumbnail string  `json:"thumbnail"`
			}
			if json.Unmarshal(out, &meta) == nil && meta.URL != "" {
				artist := strings.TrimSpace(meta.Channel)
				if artist == "" {
					artist = strings.TrimSpace(meta.Uploader)
				}
				res := &ResolvedStream{
					StreamURL:    meta.URL,
					Title:        meta.Title,
					Artist:       strings.TrimSuffix(artist, " - Topic"),
					DurationMs:   int64(meta.Duration * 1000),
					ThumbnailURL: meta.Thumbnail,
				}
				vArgs := []string{"--no-playlist", "--no-warnings"}
				vArgs = append(vArgs, ytdlpCookiesArgs()...)
				vArgs = append(vArgs, "-g", "-f", "best[height<=720][ext=mp4]/best[height<=720]/best", "--", videoURL)
				if vOut, vErr := exec.CommandContext(ctx, ytdlpPath, vArgs...).Output(); vErr == nil {
					if vLine := strings.TrimSpace(strings.SplitN(string(vOut), "\n", 2)[0]); vLine != "" {
						res.VideoStreamURL = vLine
					}
				}
				return res, nil
			}
		}
	}

	client := yt.Client{}
	video, err := client.GetVideoContext(ctx, videoURL)
	if err != nil {
		return nil, fmt.Errorf("failed to inspect video: %w", err)
	}
	audioFormats := video.Formats.WithAudioChannels().Type("audio")
	if len(audioFormats) == 0 {
		audioFormats = video.Formats.WithAudioChannels()
	}
	if len(audioFormats) == 0 {
		return nil, errors.New("no playable audio stream found")
	}
	sort.SliceStable(audioFormats, func(i, j int) bool {
		return audioFormats[i].Bitrate > audioFormats[j].Bitrate
	})
	streamURL, err := client.GetStreamURLContext(ctx, video, &audioFormats[0])
	if err != nil || streamURL == "" {
		return nil, fmt.Errorf("failed to resolve stream URL: %w", err)
	}
	var videoStreamURL string
	videoFormats := video.Formats.WithAudioChannels().Type("video/mp4")
	if len(videoFormats) == 0 {
		videoFormats = video.Formats.WithAudioChannels().Type("video")
	}
	if len(videoFormats) > 0 {
		sort.SliceStable(videoFormats, func(i, j int) bool {
			return videoFormats[i].Height > videoFormats[j].Height
		})
		// Prefer <= 720p for smooth playback
		chosen := videoFormats[len(videoFormats)-1]
		for _, vf := range videoFormats {
			if vf.Height <= 720 {
				chosen = vf
				break
			}
		}
		if vURL, vErr := client.GetStreamURLContext(ctx, video, &chosen); vErr == nil {
			videoStreamURL = vURL
		}
	}
	var thumb string
	if len(video.Thumbnails) > 0 {
		thumb = video.Thumbnails[len(video.Thumbnails)-1].URL
	}
	return &ResolvedStream{
		StreamURL:      streamURL,
		VideoStreamURL: videoStreamURL,
		Title:          video.Title,
		Artist:         strings.TrimSuffix(strings.TrimSpace(video.Author), " - Topic"),
		DurationMs:     video.Duration.Milliseconds(),
		ThumbnailURL:   thumb,
	}, nil
}

func SearchVideos(ctx context.Context, query string, limit int) ([]SearchResultItem, error) {
	if limit <= 0 || limit > 25 {
		limit = 15
	}
	q := strings.TrimSpace(query)
	if q == "" {
		return nil, nil
	}
	if ytdlpPath, err := exec.LookPath("yt-dlp"); err == nil {
		args := []string{"--flat-playlist", "--no-warnings"}
		args = append(args, ytdlpCookiesArgs()...)
		args = append(args, "-J", "--", fmt.Sprintf("ytsearch%d:%s", limit, q))
		cmd := exec.CommandContext(ctx, ytdlpPath, args...)
		if out, err := cmd.Output(); err == nil {
			var payload struct {
				Entries []struct {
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
			if json.Unmarshal(out, &payload) == nil && len(payload.Entries) > 0 {
				results := make([]SearchResultItem, 0, len(payload.Entries))
				for _, e := range payload.Entries {
					if e.ID == "" && e.URL == "" {
						continue
					}
					vURL := e.WebpageURL
					if vURL == "" && e.ID != "" {
						vURL = "https://www.youtube.com/watch?v=" + e.ID
					}
					thumb := e.Thumbnail
					if thumb == "" && len(e.Thumbnails) > 0 {
						thumb = e.Thumbnails[len(e.Thumbnails)-1].URL
					}
					artist := strings.TrimSpace(e.Channel)
					if artist == "" {
						artist = strings.TrimSpace(e.Uploader)
					}
					if artist == "" {
						artist = "YouTube"
					}
					results = append(results, SearchResultItem{
						ID:         "yt_" + e.ID,
						Title:      e.Title,
						Artist:     strings.TrimSuffix(artist, " - Topic"),
						DurationMs: int64(e.Duration * 1000),
						ArtworkURI: thumb,
						YouTubeURL: vURL,
					})
				}
				return results, nil
			}
		}
	}

	firstURL, err := SearchFirstVideoURL(ctx, q)
	if err != nil {
		return nil, err
	}
	res, err := ResolveAudioStream(ctx, firstURL)
	if err != nil {
		return nil, err
	}
	u, _ := url.Parse(firstURL)
	vid := ""
	if u != nil {
		vid = u.Query().Get("v")
	}
	return []SearchResultItem{{
		ID:         "yt_" + vid,
		Title:      res.Title,
		Artist:     res.Artist,
		DurationMs: res.DurationMs,
		ArtworkURI: res.ThumbnailURL,
		YouTubeURL: firstURL,
	}}, nil
}

func extAndMimeFromExt(ext string) (string, string) {
	switch ext {
	case ".mp3":
		return ".mp3", "audio/mpeg"
	case ".m4a":
		return ".m4a", "audio/mp4"
	case ".webm":
		return ".webm", "audio/webm"
	case ".opus":
		return ".opus", "audio/opus"
	case ".ogg":
		return ".ogg", "audio/ogg"
	case ".flac":
		return ".flac", "audio/flac"
	case ".wav":
		return ".wav", "audio/wav"
	case ".aac":
		return ".aac", "audio/aac"
	default:
		return ".m4a", "audio/mp4"
	}
}
