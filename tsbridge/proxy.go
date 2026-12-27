package tsbridge

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"strconv"
	"strings"
)

const maxPlaylistRewriteBytes = 8 * 1024 * 1024

// SetUpstream starts (or updates) a local 127.0.0.1 HTTP reverse proxy that forwards
// requests through the embedded tsnet client to targetBaseUrl and returns http://127.0.0.1:<port>.
func (b *Bridge) SetUpstream(targetBaseUrl string) (string, error) {
	normalized, err := normalizeBaseUrl(targetBaseUrl)
	if err != nil {
		return "", err
	}

	b.mu.Lock()
	srv := b.server
	b.mu.Unlock()
	if srv == nil {
		return "", errors.New("embedded Tailscale server is not started")
	}

	return b.ensureProxyWithTransport(normalized, srv.HTTPClient().Transport)
}

func (b *Bridge) ensureProxyWithTransport(normalizedTarget string, transport http.RoundTripper) (string, error) {
	b.proxyMu.Lock()
	defer b.proxyMu.Unlock()

	b.upstreamUrl = normalizedTarget
	if b.proxyAddr != "" {
		return "http://" + b.proxyAddr, nil
	}

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return "", fmt.Errorf("listen loopback proxy: %w", err)
	}
	localAddr := ln.Addr().String()
	localBase := "http://" + localAddr

	rp := &httputil.ReverseProxy{
		Transport:     transport,
		FlushInterval: -1, // Critical for live MPEG-TS & HLS streaming
		Director: func(req *http.Request) {
			b.proxyMu.Lock()
			up := b.upstreamUrl
			b.proxyMu.Unlock()

			targetUrl, parseErr := url.Parse(up)
			if parseErr != nil {
				return
			}
			req.URL.Scheme = targetUrl.Scheme
			req.URL.Host = targetUrl.Host
			req.Host = targetUrl.Host
			if targetUrl.Path != "" && targetUrl.Path != "/" {
				req.URL.Path = strings.TrimRight(targetUrl.Path, "/") + req.URL.Path
			}

			lowerPath := strings.ToLower(req.URL.Path)
			if strings.HasSuffix(lowerPath, ".m3u") || strings.HasSuffix(lowerPath, ".m3u8") {
				req.Header.Del("Accept-Encoding")
			}
		},
		ModifyResponse: func(resp *http.Response) error {
			b.proxyMu.Lock()
			up := b.upstreamUrl
			b.proxyMu.Unlock()

			if loc := resp.Header.Get("Location"); loc != "" && up != "" {
				if strings.HasPrefix(loc, up) {
					resp.Header.Set("Location", localBase+strings.TrimPrefix(loc, up))
				}
			}

			if up != "" && shouldRewritePlaylist(resp) {
				bodyBytes, readErr := io.ReadAll(io.LimitReader(resp.Body, maxPlaylistRewriteBytes+1))
				_ = resp.Body.Close()
				if readErr != nil {
					return readErr
				}
				rewritten := rewritePlaylistBytes(bodyBytes, up, localBase)
				resp.Body = io.NopCloser(bytes.NewReader(rewritten))
				resp.ContentLength = int64(len(rewritten))
				resp.Header.Set("Content-Length", strconv.Itoa(len(rewritten)))
				resp.Header.Del("Transfer-Encoding")
			}
			return nil
		},
		ErrorHandler: func(w http.ResponseWriter, r *http.Request, proxyErr error) {
			if errors.Is(proxyErr, context.Canceled) {
				return
			}
			http.Error(w, proxyErr.Error(), http.StatusBadGateway)
		},
	}

	httpSrv := &http.Server{Handler: rp}
	b.proxyServer = httpSrv
	b.proxyAddr = localAddr

	go func() {
		_ = httpSrv.Serve(ln)
	}()

	return localBase, nil
}

func (b *Bridge) closeProxy() {
	b.proxyMu.Lock()
	srv := b.proxyServer
	b.proxyServer = nil
	b.proxyAddr = ""
	b.upstreamUrl = ""
	b.proxyMu.Unlock()

	if srv != nil {
		_ = srv.Close()
	}
}

func shouldRewritePlaylist(resp *http.Response) bool {
	ct := strings.ToLower(resp.Header.Get("Content-Type"))
	if strings.Contains(ct, "mpegurl") || strings.Contains(ct, "m3u") {
		return true
	}
	if resp.Request != nil && resp.Request.URL != nil {
		path := strings.ToLower(resp.Request.URL.Path)
		return strings.HasSuffix(path, ".m3u") || strings.HasSuffix(path, ".m3u8")
	}
	return false
}

func rewritePlaylistBytes(body []byte, upstreamBase string, localBase string) []byte {
	if upstreamBase == "" || localBase == "" || len(body) > maxPlaylistRewriteBytes {
		return body
	}
	text := string(body)
	rewritten := strings.ReplaceAll(text, upstreamBase, localBase)
	return []byte(rewritten)
}

func normalizeBaseUrl(raw string) (string, error) {
	trimmed := strings.TrimSpace(strings.TrimRight(raw, "/"))
	if trimmed == "" {
		return "", errors.New("target base URL cannot be empty")
	}
	if !strings.HasPrefix(strings.ToLower(trimmed), "http://") &&
		!strings.HasPrefix(strings.ToLower(trimmed), "https://") {
		trimmed = "http://" + trimmed
	}
	parsed, err := url.Parse(trimmed)
	if err != nil || parsed.Host == "" {
		return "", fmt.Errorf("invalid target URL: %q", raw)
	}
	return strings.TrimRight(parsed.String(), "/"), nil
}
