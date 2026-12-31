package web

import (
	"embed"
	"io/fs"
	"net/http"
	"strings"
)

//go:embed static/*
var embeddedFS embed.FS

// NewHandler serves the embedded Auris Web UI and delegates /api/* and /health
// to the shared API handler so the browser runs without CORS issues.
func NewHandler(apiHandler http.Handler) http.Handler {
	staticSub, err := fs.Sub(embeddedFS, "static")
	if err != nil {
		panic("failed to load embedded static assets: " + err.Error())
	}
	fileServer := http.FileServer(http.FS(staticSub))

	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/api/") || r.URL.Path == "/health" || strings.HasPrefix(r.URL.Path, "/s/") {
			apiHandler.ServeHTTP(w, r)
			return
		}
		if r.URL.Path == "/" || strings.HasSuffix(r.URL.Path, ".html") || strings.HasSuffix(r.URL.Path, ".css") || strings.HasSuffix(r.URL.Path, ".js") {
			w.Header().Set("Cache-Control", "no-store, must-revalidate")
		}
		fileServer.ServeHTTP(w, r)
	})
}
