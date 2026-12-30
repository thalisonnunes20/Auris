package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/thalisonnunes20/auris/server/internal/api"
	"github.com/thalisonnunes20/auris/server/internal/config"
	"github.com/thalisonnunes20/auris/server/internal/db"
	"github.com/thalisonnunes20/auris/server/internal/scanner"
	"github.com/thalisonnunes20/auris/server/internal/web"
)

func main() {
	healthcheck := flag.Bool("healthcheck", false, "Probe local server /health endpoint and exit")
	flag.Parse()

	cfg := config.Load()

	if *healthcheck {
		os.Exit(runHealthcheck(cfg.BindHost, cfg.Port))
	}

	if err := cfg.EnsureDirs(); err != nil {
		log.Fatalf("failed to create data directories: %v", err)
	}

	store, err := db.Open(cfg.DBPath())
	if err != nil {
		log.Fatalf("failed to initialize database: %v", err)
	}
	defer func() {
		if err := store.Close(); err != nil {
			log.Printf("error closing database: %v", err)
		}
	}()

	// Initial scan of drop-in library/ folder
	if res, err := scanner.ScanLibrary(context.Background(), cfg, store); err != nil {
		log.Printf("initial library scan warning: %v", err)
	} else {
		log.Printf("library scan complete: added=%d removed=%d total=%d (dir=%s)",
			res.Added, res.Removed, res.Total, cfg.LibraryDir())
	}

	apiHandler := api.NewHandler(cfg, store)

	apiAddr := cfg.BindHost + ":" + cfg.Port
	apiSrv := &http.Server{
		Addr:              apiAddr,
		Handler:           apiHandler,
		ReadHeaderTimeout: 10 * time.Second,
		WriteTimeout:      0,
		IdleTimeout:       60 * time.Second,
	}

	var webSrv *http.Server
	if cfg.WebPort != "" && cfg.WebPort != "0" && cfg.WebPort != cfg.Port {
		webSrv = &http.Server{
			Addr:              cfg.BindHost + ":" + cfg.WebPort,
			Handler:           web.NewHandler(apiHandler),
			ReadHeaderTimeout: 10 * time.Second,
			WriteTimeout:      0,
			IdleTimeout:       60 * time.Second,
		}
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	go func() {
		log.Printf("Auris API v%s listening on %s (data=%s, auth=%v, api_domain=%s)",
			cfg.Version, apiAddr, cfg.DataDir, cfg.APIToken != "", cfg.APIDomain)
		if err := apiSrv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Fatalf("api server error: %v", err)
		}
	}()

	if webSrv != nil {
		go func() {
			log.Printf("Auris Web UI listening on %s:%s (web_domain=%s)", cfg.BindHost, cfg.WebPort, cfg.WebDomain)
			if err := webSrv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
				log.Fatalf("web server error: %v", err)
			}
		}()
	}

	<-ctx.Done()
	log.Println("shutting down servers...")

	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := apiSrv.Shutdown(shutdownCtx); err != nil {
		log.Printf("api graceful shutdown failed: %v", err)
	}
	if webSrv != nil {
		if err := webSrv.Shutdown(shutdownCtx); err != nil {
			log.Printf("web graceful shutdown failed: %v", err)
		}
	}
}

func runHealthcheck(bindHost, port string) int {
	host := "127.0.0.1"
	if bindHost != "" && bindHost != "0.0.0.0" {
		host = bindHost
	}
	client := &http.Client{Timeout: 3 * time.Second}
	resp, err := client.Get(fmt.Sprintf("http://%s:%s/health", host, port))
	if err != nil {
		return 1
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusOK {
		return 0
	}
	return 1
}
