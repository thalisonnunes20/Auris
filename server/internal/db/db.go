package db

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/thalisonnunes20/auris/server/internal/config"
	_ "modernc.org/sqlite"
)

const schemaSQL = `
CREATE TABLE IF NOT EXISTS tracks (
	id TEXT PRIMARY KEY,
	title TEXT NOT NULL,
	artist TEXT NOT NULL,
	album TEXT DEFAULT '',
	duration_ms INTEGER DEFAULT 0,
	spotify_id TEXT,
	source TEXT DEFAULT 'upload',
	file_name TEXT NOT NULL,
	mime_type TEXT NOT NULL,
	file_size INTEGER NOT NULL,
	cover_file TEXT,
	created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_tracks_spotify_id ON tracks (spotify_id);
CREATE INDEX IF NOT EXISTS idx_tracks_title ON tracks (title);
CREATE INDEX IF NOT EXISTS idx_tracks_source ON tracks (source);

CREATE TABLE IF NOT EXISTS saved_playlists (
	id TEXT PRIMARY KEY,
	name TEXT NOT NULL,
	source_url TEXT,
	image_url TEXT,
	tracks_json TEXT NOT NULL,
	updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS users (
	id TEXT PRIMARY KEY,
	username TEXT UNIQUE NOT NULL,
	password_hash TEXT NOT NULL,
	role TEXT NOT NULL DEFAULT 'user',
	created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sessions (
	token TEXT PRIMARY KEY,
	user_id TEXT NOT NULL,
	expires_at TEXT NOT NULL,
	created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS user_favorites (
	user_id TEXT NOT NULL,
	track_id TEXT NOT NULL,
	track_json TEXT NOT NULL,
	created_at TEXT NOT NULL,
	PRIMARY KEY (user_id, track_id)
);

CREATE TABLE IF NOT EXISTS user_playlists (
	user_id TEXT NOT NULL,
	id TEXT NOT NULL,
	name TEXT NOT NULL,
	source_url TEXT,
	image_url TEXT,
	tracks_json TEXT NOT NULL,
	updated_at TEXT NOT NULL,
	PRIMARY KEY (user_id, id)
);

CREATE TABLE IF NOT EXISTS server_settings (
	key TEXT PRIMARY KEY,
	value TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS user_history (
	user_id TEXT NOT NULL,
	track_id TEXT NOT NULL,
	track_json TEXT NOT NULL,
	played_at TEXT NOT NULL,
	PRIMARY KEY (user_id, track_id)
);

CREATE TABLE IF NOT EXISTS shared_tracks (
	id TEXT PRIMARY KEY,
	track_json TEXT NOT NULL,
	server_track_id TEXT,
	created_at TEXT NOT NULL
);
`

type Track struct {
	ID         string  `json:"id"`
	Title      string  `json:"title"`
	Artist     string  `json:"artist"`
	Album      string  `json:"album"`
	DurationMs int64   `json:"duration_ms"`
	SpotifyID  *string `json:"spotify_id"`
	Source     string  `json:"source"`
	FileName   string  `json:"file_name"`
	MimeType   string  `json:"mime_type"`
	FileSize   int64   `json:"file_size"`
	CoverFile  *string `json:"cover_file"`
	CreatedAt  string  `json:"created_at"`
}

type PlaylistTrack struct {
	ID         string `json:"id"`
	Title      string `json:"title"`
	Artist     string `json:"artist"`
	Album      string `json:"album"`
	DurationMs int64  `json:"duration_ms"`
	SpotifyID  string `json:"spotify_id"`
	ArtworkURI string `json:"artwork_uri,omitempty"`
	Source     string `json:"source,omitempty"`
	YouTubeURL string `json:"youtube_url,omitempty"`
}

type User struct {
	ID           string `json:"id"`
	Username     string `json:"username"`
	PasswordHash string `json:"-"`
	Role         string `json:"role"`
	CreatedAt    string `json:"created_at"`
}

type SavedPlaylist struct {
	ID        string          `json:"id"`
	Name      string          `json:"name"`
	SourceURL string          `json:"source_url"`
	ImageURL  string          `json:"image_url,omitempty"`
	Tracks    []PlaylistTrack `json:"tracks"`
	UpdatedAt string          `json:"updated_at"`
}

type Stats struct {
	ServerName   string `json:"server_name"`
	Version      string `json:"version"`
	TrackCount   int64  `json:"track_count"`
	TotalBytes   int64  `json:"total_bytes"`
	AuthRequired bool   `json:"auth_required"`
}

type Store struct {
	db *sql.DB
}

func Open(dbPath string) (*Store, error) {
	sqlDB, err := sql.Open("sqlite", dbPath)
	if err != nil {
		return nil, fmt.Errorf("open sqlite: %w", err)
	}
	sqlDB.SetMaxOpenConns(1)

	if _, err := sqlDB.Exec(`PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000;`); err != nil {
		_ = sqlDB.Close()
		return nil, fmt.Errorf("configure sqlite pragmas: %w", err)
	}
	if _, err := sqlDB.Exec(schemaSQL); err != nil {
		_ = sqlDB.Close()
		return nil, fmt.Errorf("init schema: %w", err)
	}
	return &Store{db: sqlDB}, nil
}

func (s *Store) Close() error {
	return s.db.Close()
}

func (s *Store) ListTracks(ctx context.Context, query, spotifyID, source string) ([]Track, error) {
	var clauses []string
	var args []any

	if trimmed := strings.TrimSpace(spotifyID); trimmed != "" {
		clauses = append(clauses, "spotify_id = ?")
		args = append(args, trimmed)
	}
	if trimmed := strings.TrimSpace(source); trimmed != "" {
		clauses = append(clauses, "LOWER(source) = LOWER(?)")
		args = append(args, trimmed)
	}
	if trimmed := strings.TrimSpace(query); trimmed != "" {
		like := "%" + trimmed + "%"
		clauses = append(clauses, "(title LIKE ? OR artist LIKE ? OR album LIKE ? OR file_name LIKE ?)")
		args = append(args, like, like, like, like)
	}

	sb := strings.Builder{}
	sb.WriteString(`SELECT id, title, artist, album, duration_ms, spotify_id, source, file_name, mime_type, file_size, cover_file, created_at FROM tracks`)
	if len(clauses) > 0 {
		sb.WriteString(" WHERE ")
		sb.WriteString(strings.Join(clauses, " AND "))
	}
	sb.WriteString(" ORDER BY created_at DESC")

	rows, err := s.db.QueryContext(ctx, sb.String(), args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	tracks := make([]Track, 0)
	for rows.Next() {
		t, err := scanTrack(rows)
		if err != nil {
			return nil, err
		}
		tracks = append(tracks, t)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return tracks, nil
}

func (s *Store) GetTrack(ctx context.Context, id string) (*Track, error) {
	row := s.db.QueryRowContext(
		ctx,
		`SELECT id, title, artist, album, duration_ms, spotify_id, source, file_name, mime_type, file_size, cover_file, created_at FROM tracks WHERE id = ?`,
		id,
	)
	t, err := scanTrack(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &t, nil
}

func (s *Store) InsertTrack(ctx context.Context, t Track) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO tracks (
			id, title, artist, album, duration_ms, spotify_id,
			source, file_name, mime_type, file_size, cover_file, created_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
		t.ID, t.Title, t.Artist, t.Album, t.DurationMs, nullString(t.SpotifyID),
		t.Source, t.FileName, t.MimeType, t.FileSize, nullString(t.CoverFile), t.CreatedAt,
	)
	return err
}

func (s *Store) UpsertTrack(ctx context.Context, t Track) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO tracks (
			id, title, artist, album, duration_ms, spotify_id,
			source, file_name, mime_type, file_size, cover_file, created_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(id) DO UPDATE SET
			title = excluded.title,
			artist = excluded.artist,
			album = excluded.album,
			duration_ms = excluded.duration_ms,
			spotify_id = excluded.spotify_id,
			source = excluded.source,
			file_name = excluded.file_name,
			mime_type = excluded.mime_type,
			file_size = excluded.file_size,
			cover_file = excluded.cover_file`,
		t.ID, t.Title, t.Artist, t.Album, t.DurationMs, nullString(t.SpotifyID),
		t.Source, t.FileName, t.MimeType, t.FileSize, nullString(t.CoverFile), t.CreatedAt,
	)
	return err
}

func (s *Store) DeleteTrack(ctx context.Context, id string) (*Track, error) {
	existing, err := s.GetTrack(ctx, id)
	if err != nil || existing == nil {
		return existing, err
	}
	if _, err := s.db.ExecContext(ctx, `DELETE FROM tracks WHERE id = ?`, id); err != nil {
		return nil, err
	}
	return existing, nil
}

func (s *Store) DeleteMissingLibraryTracks(ctx context.Context, validIDs map[string]struct{}) (int, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT id FROM tracks WHERE LOWER(source) = 'library'`)
	if err != nil {
		return 0, err
	}
	var toDelete []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			_ = rows.Close()
			return 0, err
		}
		if _, ok := validIDs[id]; !ok {
			toDelete = append(toDelete, id)
		}
	}
	if err := rows.Close(); err != nil {
		return 0, err
	}

	removed := 0
	for _, id := range toDelete {
		if _, err := s.db.ExecContext(ctx, `DELETE FROM tracks WHERE id = ?`, id); err != nil {
			return removed, err
		}
		removed++
	}
	return removed, nil
}

func (s *Store) GetStats(ctx context.Context, cfg config.Config) (Stats, error) {
	var count, totalBytes int64
	if err := s.db.QueryRowContext(
		ctx,
		`SELECT COUNT(*), COALESCE(SUM(file_size), 0) FROM tracks`,
	).Scan(&count, &totalBytes); err != nil {
		return Stats{}, err
	}
	return Stats{
		ServerName:   cfg.ServerName,
		Version:      cfg.Version,
		TrackCount:   count,
		TotalBytes:   totalBytes,
		AuthRequired: cfg.APIToken != "",
	}, nil
}

func (s *Store) ListPlaylists(ctx context.Context) ([]SavedPlaylist, error) {
	rows, err := s.db.QueryContext(
		ctx,
		`SELECT id, name, COALESCE(source_url, ''), COALESCE(image_url, ''), tracks_json, updated_at FROM saved_playlists ORDER BY updated_at DESC`,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := make([]SavedPlaylist, 0)
	for rows.Next() {
		var p SavedPlaylist
		var tracksJSON string
		if err := rows.Scan(&p.ID, &p.Name, &p.SourceURL, &p.ImageURL, &tracksJSON, &p.UpdatedAt); err != nil {
			return nil, err
		}
		if err := json.Unmarshal([]byte(tracksJSON), &p.Tracks); err != nil || p.Tracks == nil {
			p.Tracks = make([]PlaylistTrack, 0)
		}
		out = append(out, p)
	}
	return out, rows.Err()
}

func (s *Store) GetPlaylist(ctx context.Context, id string) (*SavedPlaylist, error) {
	row := s.db.QueryRowContext(
		ctx,
		`SELECT id, name, COALESCE(source_url, ''), COALESCE(image_url, ''), tracks_json, updated_at FROM saved_playlists WHERE id = ?`,
		id,
	)
	var p SavedPlaylist
	var tracksJSON string
	if err := row.Scan(&p.ID, &p.Name, &p.SourceURL, &p.ImageURL, &tracksJSON, &p.UpdatedAt); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	if err := json.Unmarshal([]byte(tracksJSON), &p.Tracks); err != nil || p.Tracks == nil {
		p.Tracks = make([]PlaylistTrack, 0)
	}
	return &p, nil
}

func (s *Store) UpsertPlaylist(ctx context.Context, p SavedPlaylist) error {
	if p.Tracks == nil {
		p.Tracks = make([]PlaylistTrack, 0)
	}
	raw, err := json.Marshal(p.Tracks)
	if err != nil {
		return err
	}
	_, err = s.db.ExecContext(
		ctx,
		`INSERT INTO saved_playlists (id, name, source_url, image_url, tracks_json, updated_at)
		VALUES (?, ?, ?, ?, ?, ?)
		ON CONFLICT(id) DO UPDATE SET
			name = excluded.name,
			source_url = excluded.source_url,
			image_url = excluded.image_url,
			tracks_json = excluded.tracks_json,
			updated_at = excluded.updated_at`,
		p.ID, p.Name, p.SourceURL, p.ImageURL, string(raw), p.UpdatedAt,
	)
	return err
}

func (s *Store) DeletePlaylist(ctx context.Context, id string) (bool, error) {
	res, err := s.db.ExecContext(ctx, `DELETE FROM saved_playlists WHERE id = ?`, id)
	if err != nil {
		return false, err
	}
	affected, _ := res.RowsAffected()
	return affected > 0, nil
}

// --- Users, Sessions & Per-User Sync ---

func (s *Store) CountUsers(ctx context.Context) (int, error) {
	var count int
	err := s.db.QueryRowContext(ctx, `SELECT COUNT(*) FROM users`).Scan(&count)
	return count, err
}

func (s *Store) CreateUser(ctx context.Context, u User) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO users (id, username, password_hash, role, created_at) VALUES (?, ?, ?, ?, ?)`,
		u.ID, strings.ToLower(strings.TrimSpace(u.Username)), u.PasswordHash, u.Role, u.CreatedAt,
	)
	return err
}

func (s *Store) GetUserByUsername(ctx context.Context, username string) (*User, error) {
	row := s.db.QueryRowContext(
		ctx,
		`SELECT id, username, password_hash, role, created_at FROM users WHERE LOWER(username) = LOWER(?)`,
		strings.TrimSpace(username),
	)
	var u User
	if err := row.Scan(&u.ID, &u.Username, &u.PasswordHash, &u.Role, &u.CreatedAt); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &u, nil
}

func (s *Store) CreateSession(ctx context.Context, token, userID, expiresAt, createdAt string) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO sessions (token, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)`,
		token, userID, expiresAt, createdAt,
	)
	return err
}

func (s *Store) GetSessionUser(ctx context.Context, token string) (*User, error) {
	row := s.db.QueryRowContext(
		ctx,
		`SELECT u.id, u.username, u.password_hash, u.role, u.created_at
		 FROM sessions s
		 JOIN users u ON u.id = s.user_id
		 WHERE s.token = ?`,
		token,
	)
	var u User
	if err := row.Scan(&u.ID, &u.Username, &u.PasswordHash, &u.Role, &u.CreatedAt); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &u, nil
}

func (s *Store) DeleteSession(ctx context.Context, token string) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM sessions WHERE token = ?`, token)
	return err
}

func (s *Store) ListUserFavorites(ctx context.Context, userID string) ([]json.RawMessage, error) {
	rows, err := s.db.QueryContext(
		ctx,
		`SELECT track_json FROM user_favorites WHERE user_id = ? ORDER BY created_at DESC`,
		userID,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := make([]json.RawMessage, 0)
	for rows.Next() {
		var raw string
		if err := rows.Scan(&raw); err != nil {
			return nil, err
		}
		out = append(out, json.RawMessage(raw))
	}
	return out, rows.Err()
}

func (s *Store) ToggleUserFavorite(ctx context.Context, userID, trackID, trackJSON, createdAt string) (bool, error) {
	var exists int
	err := s.db.QueryRowContext(
		ctx,
		`SELECT 1 FROM user_favorites WHERE user_id = ? AND track_id = ?`,
		userID, trackID,
	).Scan(&exists)

	if err == nil {
		_, delErr := s.db.ExecContext(
			ctx,
			`DELETE FROM user_favorites WHERE user_id = ? AND track_id = ?`,
			userID, trackID,
		)
		return false, delErr
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return false, err
	}

	_, insErr := s.db.ExecContext(
		ctx,
		`INSERT INTO user_favorites (user_id, track_id, track_json, created_at) VALUES (?, ?, ?, ?)`,
		userID, trackID, trackJSON, createdAt,
	)
	return true, insErr
}

func (s *Store) ListUserPlaylists(ctx context.Context, userID string) ([]SavedPlaylist, error) {
	rows, err := s.db.QueryContext(
		ctx,
		`SELECT id, name, COALESCE(source_url, ''), COALESCE(image_url, ''), tracks_json, updated_at
		 FROM user_playlists WHERE user_id = ? ORDER BY updated_at DESC`,
		userID,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := make([]SavedPlaylist, 0)
	for rows.Next() {
		var p SavedPlaylist
		var tracksJSON string
		if err := rows.Scan(&p.ID, &p.Name, &p.SourceURL, &p.ImageURL, &tracksJSON, &p.UpdatedAt); err != nil {
			return nil, err
		}
		if err := json.Unmarshal([]byte(tracksJSON), &p.Tracks); err != nil || p.Tracks == nil {
			p.Tracks = make([]PlaylistTrack, 0)
		}
		out = append(out, p)
	}
	return out, rows.Err()
}

func (s *Store) UpsertUserPlaylist(ctx context.Context, userID string, p SavedPlaylist) error {
	if p.Tracks == nil {
		p.Tracks = make([]PlaylistTrack, 0)
	}
	raw, err := json.Marshal(p.Tracks)
	if err != nil {
		return err
	}
	_, err = s.db.ExecContext(
		ctx,
		`INSERT INTO user_playlists (user_id, id, name, source_url, image_url, tracks_json, updated_at)
		 VALUES (?, ?, ?, ?, ?, ?, ?)
		 ON CONFLICT(user_id, id) DO UPDATE SET
			name = excluded.name,
			source_url = excluded.source_url,
			image_url = excluded.image_url,
			tracks_json = excluded.tracks_json,
			updated_at = excluded.updated_at`,
		userID, p.ID, p.Name, p.SourceURL, p.ImageURL, string(raw), p.UpdatedAt,
	)
	return err
}

func (s *Store) DeleteUserPlaylist(ctx context.Context, userID, id string) (bool, error) {
	res, err := s.db.ExecContext(ctx, `DELETE FROM user_playlists WHERE user_id = ? AND id = ?`, userID, id)
	if err != nil {
		return false, err
	}
	affected, _ := res.RowsAffected()
	return affected > 0, nil
}

func (s *Store) GetSetting(ctx context.Context, key string) (string, bool, error) {
	var val string
	err := s.db.QueryRowContext(ctx, `SELECT value FROM server_settings WHERE key = ?`, key).Scan(&val)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	if err != nil {
		return "", false, err
	}
	return val, true, nil
}

func (s *Store) SetSetting(ctx context.Context, key, value string) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO server_settings (key, value) VALUES (?, ?)
		 ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
		key, value,
	)
	return err
}

func (s *Store) ListUsers(ctx context.Context) ([]User, error) {
	rows, err := s.db.QueryContext(
		ctx,
		`SELECT id, username, password_hash, role, created_at FROM users ORDER BY created_at ASC`,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := make([]User, 0)
	for rows.Next() {
		var u User
		if err := rows.Scan(&u.ID, &u.Username, &u.PasswordHash, &u.Role, &u.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, u)
	}
	return out, rows.Err()
}

func (s *Store) GetUserByID(ctx context.Context, id string) (*User, error) {
	row := s.db.QueryRowContext(
		ctx,
		`SELECT id, username, password_hash, role, created_at FROM users WHERE id = ?`,
		id,
	)
	var u User
	if err := row.Scan(&u.ID, &u.Username, &u.PasswordHash, &u.Role, &u.CreatedAt); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &u, nil
}

func (s *Store) UpdateUserRole(ctx context.Context, id, role string) (bool, error) {
	res, err := s.db.ExecContext(ctx, `UPDATE users SET role = ? WHERE id = ?`, role, id)
	if err != nil {
		return false, err
	}
	affected, _ := res.RowsAffected()
	return affected > 0, nil
}

func (s *Store) UpdateUserPassword(ctx context.Context, id, passwordHash string) (bool, error) {
	res, err := s.db.ExecContext(ctx, `UPDATE users SET password_hash = ? WHERE id = ?`, passwordHash, id)
	if err != nil {
		return false, err
	}
	affected, _ := res.RowsAffected()
	return affected > 0, nil
}

func (s *Store) DeleteUser(ctx context.Context, id string) (bool, error) {
	_, _ = s.db.ExecContext(ctx, `DELETE FROM sessions WHERE user_id = ?`, id)
	_, _ = s.db.ExecContext(ctx, `DELETE FROM user_favorites WHERE user_id = ?`, id)
	_, _ = s.db.ExecContext(ctx, `DELETE FROM user_playlists WHERE user_id = ?`, id)
	res, err := s.db.ExecContext(ctx, `DELETE FROM users WHERE id = ?`, id)
	if err != nil {
		return false, err
	}
	affected, _ := res.RowsAffected()
	return affected > 0, nil
}

func (s *Store) UpdateTrackMetadata(ctx context.Context, id, title, artist, album, source string) (*Track, error) {
	_, err := s.db.ExecContext(
		ctx,
		`UPDATE tracks SET title = ?, artist = ?, album = ?, source = ? WHERE id = ?`,
		title, artist, album, source, id,
	)
	if err != nil {
		return nil, err
	}
	return s.GetTrack(ctx, id)
}

func (s *Store) SetTrackCover(ctx context.Context, id, coverFile string) error {
	_, err := s.db.ExecContext(
		ctx,
		`UPDATE tracks SET cover_file = ? WHERE id = ?`,
		coverFile, id,
	)
	return err
}

func (s *Store) RecordUserHistory(ctx context.Context, userID, trackID, trackJSON, playedAt string) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO user_history (user_id, track_id, track_json, played_at)
		 VALUES (?, ?, ?, ?)
		 ON CONFLICT(user_id, track_id) DO UPDATE SET
			track_json = excluded.track_json,
			played_at = excluded.played_at`,
		userID, trackID, trackJSON, playedAt,
	)
	return err
}

func (s *Store) ListUserHistory(ctx context.Context, userID string, limit int) ([]json.RawMessage, error) {
	if limit <= 0 {
		limit = 100
	}
	rows, err := s.db.QueryContext(
		ctx,
		`SELECT track_json FROM user_history WHERE user_id = ? ORDER BY played_at DESC LIMIT ?`,
		userID, limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := make([]json.RawMessage, 0)
	for rows.Next() {
		var raw string
		if err := rows.Scan(&raw); err != nil {
			return nil, err
		}
		out = append(out, json.RawMessage(raw))
	}
	return out, rows.Err()
}

func (s *Store) CreateSharedTrack(ctx context.Context, id, trackJSON, serverTrackID, createdAt string) error {
	_, err := s.db.ExecContext(
		ctx,
		`INSERT INTO shared_tracks (id, track_json, server_track_id, created_at) VALUES (?, ?, ?, ?)`,
		id, trackJSON, serverTrackID, createdAt,
	)
	return err
}

func (s *Store) GetSharedTrack(ctx context.Context, id string) (trackJSON string, serverTrackID string, found bool, err error) {
	var srv sql.NullString
	err = s.db.QueryRowContext(
		ctx,
		`SELECT track_json, server_track_id FROM shared_tracks WHERE id = ?`,
		id,
	).Scan(&trackJSON, &srv)
	if errors.Is(err, sql.ErrNoRows) {
		return "", "", false, nil
	}
	if err != nil {
		return "", "", false, err
	}
	return trackJSON, srv.String, true, nil
}

type scanner interface {
	Scan(dest ...any) error
}

func scanTrack(s scanner) (Track, error) {
	var t Track
	var spotifyID, coverFile sql.NullString
	err := s.Scan(
		&t.ID, &t.Title, &t.Artist, &t.Album, &t.DurationMs, &spotifyID,
		&t.Source, &t.FileName, &t.MimeType, &t.FileSize, &coverFile, &t.CreatedAt,
	)
	if err != nil {
		return Track{}, err
	}
	if spotifyID.Valid {
		v := spotifyID.String
		t.SpotifyID = &v
	}
	if coverFile.Valid {
		v := coverFile.String
		t.CoverFile = &v
	}
	return t, nil
}

func nullString(s *string) sql.NullString {
	if s == nil || *s == "" {
		return sql.NullString{Valid: false}
	}
	return sql.NullString{String: *s, Valid: true}
}
