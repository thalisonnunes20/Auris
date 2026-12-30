package scanner

import (
	"context"
	"crypto/sha1"
	"encoding/hex"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/dhowden/tag"
	"github.com/thalisonnunes20/auris/server/internal/config"
	"github.com/thalisonnunes20/auris/server/internal/db"
)

var SupportedAudioExtensions = map[string]string{
	".mp3":  "audio/mpeg",
	".m4a":  "audio/mp4",
	".aac":  "audio/aac",
	".opus": "audio/opus",
	".ogg":  "audio/ogg",
	".flac": "audio/flac",
	".wav":  "audio/wav",
	".webm": "audio/webm",
}

type ScanResult struct {
	Added   int `json:"added"`
	Removed int `json:"removed"`
	Total   int `json:"total"`
}

func ScanLibrary(ctx context.Context, cfg config.Config, store *db.Store) (ScanResult, error) {
	libDir := cfg.LibraryDir()
	if err := os.MkdirAll(libDir, 0o755); err != nil {
		return ScanResult{}, err
	}

	existingList, err := store.ListTracks(ctx, "", "", "library")
	if err != nil {
		return ScanResult{}, err
	}
	existingByID := make(map[string]db.Track, len(existingList))
	for _, t := range existingList {
		existingByID[t.ID] = t
	}

	validIDs := make(map[string]struct{})
	added := 0

	err = filepath.WalkDir(libDir, func(path string, d fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return nil
		}
		if err := ctx.Err(); err != nil {
			return err
		}
		name := d.Name()
		if strings.HasPrefix(name, ".") {
			if d.IsDir() {
				return filepath.SkipDir
			}
			return nil
		}
		if d.IsDir() {
			return nil
		}

		ext := strings.ToLower(filepath.Ext(name))
		mimeType, ok := SupportedAudioExtensions[ext]
		if !ok {
			return nil
		}

		info, err := d.Info()
		if err != nil || info.Size() <= 0 {
			return nil
		}

		rel, err := filepath.Rel(libDir, path)
		if err != nil {
			return nil
		}
		relSlash := filepath.ToSlash(rel)
		id := libraryTrackID(relSlash)
		validIDs[id] = struct{}{}

		if prev, exists := existingByID[id]; exists && prev.FileSize == info.Size() {
			return nil
		}

		title, artist, album := readTagsOrFallback(path, name)
		record := db.Track{
			ID:        id,
			Title:     title,
			Artist:    artist,
			Album:     album,
			Source:    "library",
			FileName:  relSlash,
			MimeType:  mimeType,
			FileSize:  info.Size(),
			CreatedAt: info.ModTime().UTC().Format(time.RFC3339Nano),
		}
		if err := store.UpsertTrack(ctx, record); err != nil {
			return err
		}
		if _, existed := existingByID[id]; !existed {
			added++
		}
		return nil
	})
	if err != nil {
		return ScanResult{}, err
	}

	removed, err := store.DeleteMissingLibraryTracks(ctx, validIDs)
	if err != nil {
		return ScanResult{}, err
	}

	return ScanResult{
		Added:   added,
		Removed: removed,
		Total:   len(validIDs),
	}, nil
}

func libraryTrackID(relSlash string) string {
	sum := sha1.Sum([]byte(relSlash))
	return "lib_" + hex.EncodeToString(sum[:])[:24]
}

func readTagsOrFallback(path, fileName string) (title, artist, album string) {
	if f, err := os.Open(path); err == nil {
		defer f.Close()
		if meta, err := tag.ReadFrom(f); err == nil && meta != nil {
			title = strings.TrimSpace(meta.Title())
			artist = strings.TrimSpace(meta.Artist())
			album = strings.TrimSpace(meta.Album())
		}
	}

	fallbackTitle, fallbackArtist := parseFilenameFallback(fileName)
	if title == "" {
		title = fallbackTitle
	}
	if artist == "" {
		artist = fallbackArtist
	}
	return title, artist, album
}

func parseFilenameFallback(fileName string) (title, artist string) {
	base := filepath.Base(fileName)
	stem := strings.TrimSpace(strings.TrimSuffix(base, filepath.Ext(base)))
	if stem == "" {
		return "Sem título", "Artista desconhecido"
	}
	if parts := strings.SplitN(stem, " - ", 2); len(parts) == 2 {
		a := strings.TrimSpace(parts[0])
		t := strings.TrimSpace(parts[1])
		if t == "" {
			t = stem
		}
		if a == "" {
			a = "Artista desconhecido"
		}
		return t, a
	}
	return stem, "Artista desconhecido"
}
