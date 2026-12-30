package catalog

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"
)

type TrackItem struct {
	ID         string `json:"id"`
	Title      string `json:"title"`
	Artist     string `json:"artist"`
	Album      string `json:"album"`
	DurationMs int64  `json:"duration_ms"`
	ArtworkURI string `json:"artwork_uri,omitempty"`
}

type AlbumItem struct {
	ID         string `json:"id"`
	Title      string `json:"title"`
	Artist     string `json:"artist"`
	CoverURL   string `json:"cover_url,omitempty"`
	TrackCount int    `json:"track_count"`
}

type ArtistItem struct {
	ID         string `json:"id"`
	Name       string `json:"name"`
	PictureURL string `json:"picture_url,omitempty"`
	Fans       int64  `json:"fans"`
}

type SearchResult struct {
	Tracks  []TrackItem  `json:"tracks"`
	Albums  []AlbumItem  `json:"albums"`
	Artists []ArtistItem `json:"artists"`
}

var client = &http.Client{Timeout: 15 * time.Second}

func Search(ctx context.Context, query string) (SearchResult, error) {
	clean := strings.TrimSpace(query)
	if clean == "" {
		return SearchResult{
			Tracks:  []TrackItem{},
			Albums:  []AlbumItem{},
			Artists: []ArtistItem{},
		}, nil
	}
	encoded := url.QueryEscape(clean)

	var (
		wg      sync.WaitGroup
		tracks  = []TrackItem{}
		albums  = []AlbumItem{}
		artists = []ArtistItem{}
	)

	wg.Add(3)
	go func() {
		defer wg.Done()
		if res, err := fetchTracks(ctx, "https://api.deezer.com/search/track?q="+encoded+"&limit=20"); err == nil {
			tracks = res
		}
	}()
	go func() {
		defer wg.Done()
		if res, err := fetchAlbums(ctx, "https://api.deezer.com/search/album?q="+encoded+"&limit=10"); err == nil {
			albums = res
		}
	}()
	go func() {
		defer wg.Done()
		if res, err := fetchArtists(ctx, "https://api.deezer.com/search/artist?q="+encoded+"&limit=10"); err == nil {
			artists = res
		}
	}()
	wg.Wait()

	return SearchResult{Tracks: tracks, Albums: albums, Artists: artists}, nil
}

func AlbumTracks(ctx context.Context, albumID string) ([]TrackItem, error) {
	var raw struct {
		Title string `json:"title"`
		Cover string `json:"cover_big"`
		Artist struct {
			Name string `json:"name"`
		} `json:"artist"`
		Tracks struct {
			Data []struct {
				ID       json.RawMessage `json:"id"`
				Title    string          `json:"title"`
				Duration int64           `json:"duration"`
				Artist   struct {
					Name string `json:"name"`
				} `json:"artist"`
			} `json:"data"`
		} `json:"tracks"`
	}
	if err := getJSON(ctx, fmt.Sprintf("https://api.deezer.com/album/%s", url.PathEscape(albumID)), &raw); err != nil {
		return nil, err
	}
	out := make([]TrackItem, 0, len(raw.Tracks.Data))
	for _, t := range raw.Tracks.Data {
		artist := strings.TrimSpace(t.Artist.Name)
		if artist == "" {
			artist = raw.Artist.Name
		}
		out = append(out, TrackItem{
			ID:         "cat_" + strings.Trim(string(t.ID), `"`),
			Title:      t.Title,
			Artist:     artist,
			Album:      raw.Title,
			DurationMs: t.Duration * 1000,
			ArtworkURI: raw.Cover,
		})
	}
	return out, nil
}

func ArtistTopTracks(ctx context.Context, artistID string) ([]TrackItem, error) {
	return fetchTracks(ctx, fmt.Sprintf("https://api.deezer.com/artist/%s/top?limit=25", url.PathEscape(artistID)))
}

func fetchTracks(ctx context.Context, targetURL string) ([]TrackItem, error) {
	var raw struct {
		Data []struct {
			ID       json.RawMessage `json:"id"`
			Title    string          `json:"title"`
			Duration int64           `json:"duration"`
			Artist   struct {
				Name string `json:"name"`
			} `json:"artist"`
			Album struct {
				Title  string `json:"title"`
				Big    string `json:"cover_big"`
				Medium string `json:"cover_medium"`
			} `json:"album"`
		} `json:"data"`
	}
	if err := getJSON(ctx, targetURL, &raw); err != nil {
		return nil, err
	}
	out := make([]TrackItem, 0, len(raw.Data))
	for _, t := range raw.Data {
		cover := t.Album.Big
		if cover == "" {
			cover = t.Album.Medium
		}
		out = append(out, TrackItem{
			ID:         "cat_" + strings.Trim(string(t.ID), `"`),
			Title:      t.Title,
			Artist:     t.Artist.Name,
			Album:      t.Album.Title,
			DurationMs: t.Duration * 1000,
			ArtworkURI: cover,
		})
	}
	return out, nil
}

func fetchAlbums(ctx context.Context, targetURL string) ([]AlbumItem, error) {
	var raw struct {
		Data []struct {
			ID       json.RawMessage `json:"id"`
			Title    string          `json:"title"`
			NbTracks int             `json:"nb_tracks"`
			Big      string          `json:"cover_big"`
			Medium   string          `json:"cover_medium"`
			Artist   struct {
				Name string `json:"name"`
			} `json:"artist"`
		} `json:"data"`
	}
	if err := getJSON(ctx, targetURL, &raw); err != nil {
		return nil, err
	}
	out := make([]AlbumItem, 0, len(raw.Data))
	for _, a := range raw.Data {
		cover := a.Big
		if cover == "" {
			cover = a.Medium
		}
		out = append(out, AlbumItem{
			ID:         strings.Trim(string(a.ID), `"`),
			Title:      a.Title,
			Artist:     a.Artist.Name,
			CoverURL:   cover,
			TrackCount: a.NbTracks,
		})
	}
	return out, nil
}

func fetchArtists(ctx context.Context, targetURL string) ([]ArtistItem, error) {
	var raw struct {
		Data []struct {
			ID     json.RawMessage `json:"id"`
			Name   string          `json:"name"`
			Medium string          `json:"picture_medium"`
			Big    string          `json:"picture_big"`
			Fans   int64           `json:"nb_fan"`
		} `json:"data"`
	}
	if err := getJSON(ctx, targetURL, &raw); err != nil {
		return nil, err
	}
	out := make([]ArtistItem, 0, len(raw.Data))
	for _, a := range raw.Data {
		pic := a.Medium
		if pic == "" {
			pic = a.Big
		}
		out = append(out, ArtistItem{
			ID:         strings.Trim(string(a.ID), `"`),
			Name:       a.Name,
			PictureURL: pic,
			Fans:       a.Fans,
		})
	}
	return out, nil
}

func getJSON(ctx context.Context, targetURL string, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, targetURL, nil)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", "Auris-Server/0.2")
	resp, err := client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("catalog HTTP %d", resp.StatusCode)
	}
	return json.NewDecoder(resp.Body).Decode(out)
}
