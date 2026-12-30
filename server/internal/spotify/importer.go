package spotify

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"strings"
	"time"

	"github.com/thalisonnunes20/auris/server/internal/db"
)

var (
	spotifyURIRegex  = regexp.MustCompile(`^spotify:(playlist|track|album):([A-Za-z0-9]+)`)
	spotifyURLRegex  = regexp.MustCompile(`open\.spotify\.com/(?:intl-[a-z]{2}/)?(playlist|track|album)/([A-Za-z0-9]+)`)
	nextDataRegex    = regexp.MustCompile(`(?s)<script id="__NEXT_DATA__" type="application/json">(.*?)</script>`)
	spotifyClient    = &http.Client{Timeout: 20 * time.Second}
)

func ParseLink(raw string) (kind, id string, ok bool) {
	input := strings.TrimSpace(raw)
	if m := spotifyURIRegex.FindStringSubmatch(input); len(m) == 3 {
		return m[1], m[2], true
	}
	if m := spotifyURLRegex.FindStringSubmatch(input); len(m) == 3 {
		return m[1], m[2], true
	}
	return "", "", false
}

func ImportPublicLink(ctx context.Context, rawURL string) (db.SavedPlaylist, error) {
	kind, id, ok := ParseLink(rawURL)
	if !ok {
		return db.SavedPlaylist{}, errors.New("link inválido: cole uma URL de playlist, álbum ou faixa do Spotify")
	}

	embedURL := fmt.Sprintf("https://open.spotify.com/embed/%s/%s", kind, id)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, embedURL, nil)
	if err != nil {
		return db.SavedPlaylist{}, err
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")

	resp, err := spotifyClient.Do(req)
	if err != nil {
		return db.SavedPlaylist{}, err
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return db.SavedPlaylist{}, fmt.Errorf("não foi possível acessar o link público do Spotify (HTTP %d)", resp.StatusCode)
	}

	bodyBytes, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return db.SavedPlaylist{}, err
	}

	match := nextDataRegex.FindSubmatch(bodyBytes)
	if len(match) < 2 {
		return db.SavedPlaylist{}, errors.New("formato de página do Spotify inesperado")
	}

	var parsed struct {
		Props struct {
			PageProps struct {
				State struct {
					Data struct {
						Entity struct {
							ID             string `json:"id"`
							Title          string `json:"title"`
							Name           string `json:"name"`
							Subtitle       string `json:"subtitle"`
							Duration       int64  `json:"duration"`
							VisualIdentity struct {
								Image []struct {
									URL string `json:"url"`
								} `json:"image"`
							} `json:"visualIdentity"`
							Artists []struct {
								Name string `json:"name"`
							} `json:"artists"`
							TrackList []struct {
								URI      string `json:"uri"`
								Title    string `json:"title"`
								Subtitle string `json:"subtitle"`
								Duration int64  `json:"duration"`
							} `json:"trackList"`
						} `json:"entity"`
					} `json:"data"`
				} `json:"state"`
			} `json:"pageProps"`
		} `json:"props"`
	}

	if err := json.Unmarshal(match[1], &parsed); err != nil {
		return db.SavedPlaylist{}, err
	}

	entity := parsed.Props.PageProps.State.Data.Entity
	name := strings.TrimSpace(entity.Title)
	if name == "" {
		name = strings.TrimSpace(entity.Name)
	}
	if name == "" {
		name = "Spotify"
	}

	coverURL := ""
	if len(entity.VisualIdentity.Image) > 0 {
		coverURL = entity.VisualIdentity.Image[0].URL
	}

	tracks := make([]db.PlaylistTrack, 0)
	if kind == "track" {
		sid := entity.ID
		if sid == "" {
			sid = id
		}
		var artistParts []string
		for _, a := range entity.Artists {
			if strings.TrimSpace(a.Name) != "" {
				artistParts = append(artistParts, strings.TrimSpace(a.Name))
			}
		}
		artist := strings.Join(artistParts, ", ")
		if artist == "" {
			artist = strings.TrimSpace(strings.ReplaceAll(entity.Subtitle, "\u00a0", " "))
		}
		if artist == "" {
			artist = "Artista desconhecido"
		}
		tracks = append(tracks, db.PlaylistTrack{
			ID:         "sp_" + sid,
			Title:      name,
			Artist:     artist,
			DurationMs: entity.Duration,
			SpotifyID:  sid,
			ArtworkURI: coverURL,
		})
	} else {
		for i, item := range entity.TrackList {
			sid := item.URI
			if idx := strings.LastIndex(sid, ":"); idx >= 0 && idx+1 < len(sid) {
				sid = sid[idx+1:]
			}
			if sid == "" {
				sid = fmt.Sprintf("%s_%d", id, i)
			}
			artist := strings.TrimSpace(strings.ReplaceAll(item.Subtitle, "\u00a0", " "))
			if artist == "" {
				artist = "Artista desconhecido"
			}
			trackArt := ""
			if kind == "album" {
				trackArt = coverURL
			}
			tracks = append(tracks, db.PlaylistTrack{
				ID:         "sp_" + sid,
				Title:      strings.TrimSpace(item.Title),
				Artist:     artist,
				Album:      name,
				DurationMs: item.Duration,
				SpotifyID:  sid,
				ArtworkURI: trackArt,
			})
		}
	}

	if len(tracks) == 0 {
		return db.SavedPlaylist{}, errors.New("nenhuma faixa encontrada (verifique se a playlist é pública)")
	}

	return db.SavedPlaylist{
		ID:        fmt.Sprintf("sp_saved_%s_%s", kind, id),
		Name:      name,
		SourceURL: strings.TrimSpace(rawURL),
		ImageURL:  coverURL,
		Tracks:    tracks,
		UpdatedAt: time.Now().UTC().Format(time.RFC3339Nano),
	}, nil
}
