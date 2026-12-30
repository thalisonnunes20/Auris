package api

import (
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

type rateAttempt struct {
	count       int
	windowStart time.Time
	blockedTill time.Time
}

type authRateLimiter struct {
	mu       sync.Mutex
	attempts map[string]*rateAttempt
}

func newAuthRateLimiter() *authRateLimiter {
	return &authRateLimiter{
		attempts: make(map[string]*rateAttempt),
	}
}

func (l *authRateLimiter) check(key string, now time.Time) (allowed bool, retryAfter time.Duration) {
	l.mu.Lock()
	defer l.mu.Unlock()

	entry, ok := l.attempts[key]
	if !ok {
		return true, 0
	}
	if now.Before(entry.blockedTill) {
		return false, entry.blockedTill.Sub(now)
	}
	if now.Sub(entry.windowStart) > 5*time.Minute {
		delete(l.attempts, key)
		return true, 0
	}
	return true, 0
}

func (l *authRateLimiter) recordFailure(key string, now time.Time, maxAttempts int, blockDuration time.Duration) {
	l.mu.Lock()
	defer l.mu.Unlock()

	entry, ok := l.attempts[key]
	if !ok || now.Sub(entry.windowStart) > 5*time.Minute {
		l.attempts[key] = &rateAttempt{
			count:       1,
			windowStart: now,
		}
		return
	}
	entry.count++
	if entry.count >= maxAttempts {
		entry.blockedTill = now.Add(blockDuration)
	}
}

func (l *authRateLimiter) reset(key string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	delete(l.attempts, key)
}

func clientIP(r *http.Request) string {
	if xff := strings.TrimSpace(r.Header.Get("X-Forwarded-For")); xff != "" {
		if first, _, ok := strings.Cut(xff, ","); ok {
			return strings.TrimSpace(first)
		}
		return xff
	}
	host, _, err := net.SplitHostPort(strings.TrimSpace(r.RemoteAddr))
	if err == nil && host != "" {
		return host
	}
	return strings.TrimSpace(r.RemoteAddr)
}
