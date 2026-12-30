package config

import (
	"errors"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

const Version = "0.2.0"

var ErrInvalidPath = errors.New("invalid file path")

type Config struct {
	ServerName        string
	APIToken          string
	AllowRegistration bool
	DataDir           string
	LibraryDirPath    string
	BindHost          string
	Port              string
	WebPort           string
	APIDomain         string
	WebDomain         string
	MaxUploadMB       int
	Version           string
}

func Load() Config {
	maxUploadMB := 100
	if raw := strings.TrimSpace(os.Getenv("AURIS_MAX_UPLOAD_MB")); raw != "" {
		if parsed, err := strconv.Atoi(raw); err == nil && parsed > 0 {
			maxUploadMB = parsed
		}
	}

	dataDir := getEnvOrDefault("AURIS_DATA_DIR", "./data")
	libraryDir := getEnvOrDefault("AURIS_LIBRARY_DIR", filepath.Join(dataDir, "library"))

	allowReg := true
	if raw := strings.ToLower(strings.TrimSpace(os.Getenv("AURIS_ALLOW_REGISTRATION"))); raw == "false" || raw == "0" || raw == "no" {
		allowReg = false
	}

	return Config{
		ServerName:        getEnvOrDefault("AURIS_SERVER_NAME", "Auris Server"),
		APIToken:          strings.TrimSpace(os.Getenv("AURIS_API_TOKEN")),
		AllowRegistration: allowReg,
		DataDir:           dataDir,
		LibraryDirPath:    libraryDir,
		BindHost:          strings.TrimSpace(os.Getenv("AURIS_BIND_HOST")),
		Port:              getEnvOrDefault("AURIS_PORT", "8787"),
		WebPort:           strings.TrimSpace(getEnvOrDefault("AURIS_WEB_PORT", "8788")),
		APIDomain:         strings.TrimSpace(os.Getenv("AURIS_API_DOMAIN")),
		WebDomain:         strings.TrimSpace(os.Getenv("AURIS_WEB_DOMAIN")),
		MaxUploadMB:       maxUploadMB,
		Version:           Version,
	}
}

func (c Config) DBDir() string {
	return filepath.Join(c.DataDir, "db")
}

func (c Config) DBPath() string {
	return filepath.Join(c.DBDir(), "auris.db")
}

func (c Config) LibraryDir() string {
	if c.LibraryDirPath != "" {
		return c.LibraryDirPath
	}
	return filepath.Join(c.DataDir, "library")
}

func (c Config) MediaDir() string {
	return filepath.Join(c.DataDir, "media")
}

func (c Config) MediaSpotifyDir() string {
	return filepath.Join(c.MediaDir(), "spotify")
}

func (c Config) MediaYouTubeDir() string {
	return filepath.Join(c.MediaDir(), "youtube")
}

func (c Config) MediaUploadsDir() string {
	return filepath.Join(c.MediaDir(), "uploads")
}

func (c Config) CoversDir() string {
	return filepath.Join(c.MediaDir(), "covers")
}

func (c Config) MaxUploadBytes() int64 {
	return int64(c.MaxUploadMB) * 1024 * 1024
}

func (c Config) EnsureDirs() error {
	dirs := []string{
		c.DBDir(),
		c.LibraryDir(),
		c.MediaDir(),
		c.MediaSpotifyDir(),
		c.MediaYouTubeDir(),
		c.MediaUploadsDir(),
		c.CoversDir(),
	}
	for _, dir := range dirs {
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return err
		}
	}
	return nil
}

// ResolveTrackPath returns the absolute safe filesystem path for a track,
// guarding against path traversal outside LibraryDir or MediaDir.
func (c Config) ResolveTrackPath(source, fileName string) (string, error) {
	baseDir := c.MediaDir()
	if strings.EqualFold(source, "library") {
		baseDir = c.LibraryDir()
	}

	absBase, err := filepath.Abs(baseDir)
	if err != nil {
		return "", err
	}

	cleanedRel := filepath.FromSlash(strings.TrimPrefix(strings.ReplaceAll(fileName, "\\", "/"), "/"))
	if cleanedRel == "" || cleanedRel == "." {
		return "", ErrInvalidPath
	}

	absTarget, err := filepath.Abs(filepath.Join(absBase, cleanedRel))
	if err != nil {
		return "", err
	}

	relCheck, err := filepath.Rel(absBase, absTarget)
	if err != nil || relCheck == ".." || strings.HasPrefix(relCheck, ".."+string(os.PathSeparator)) {
		return "", ErrInvalidPath
	}

	return absTarget, nil
}

func getEnvOrDefault(key, fallback string) string {
	if val := strings.TrimSpace(os.Getenv(key)); val != "" {
		return val
	}
	return fallback
}
