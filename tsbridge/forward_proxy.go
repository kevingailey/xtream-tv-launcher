package tsbridge

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"strings"
	"time"
)

type dialContextFunc func(ctx context.Context, network, addr string) (net.Conn, error)

// StartForwardProxy starts a local loopback HTTP/CONNECT proxy backed by tsnet.Dial,
// allowing in-app clients (OpenAI/LLM, multi-room TV control, etc.) to reach any tailnet host.
func (b *Bridge) StartForwardProxy() (string, error) {
	b.mu.Lock()
	srv := b.server
	b.mu.Unlock()
	if srv == nil {
		return "", errors.New("embedded Tailscale server is not started")
	}
	return b.startForwardProxyWithDialer(srv.Dial)
}

func (b *Bridge) startForwardProxyWithDialer(dialFn dialContextFunc) (string, error) {
	b.forwardMu.Lock()
	defer b.forwardMu.Unlock()

	if b.forwardAddr != "" && b.forwardServer != nil {
		return b.forwardAddr, nil
	}

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return "", fmt.Errorf("listen forward proxy: %w", err)
	}

	transport := &http.Transport{
		DialContext:           dialFn,
		MaxIdleConns:          32,
		IdleConnTimeout:       60 * time.Second,
		ResponseHeaderTimeout: 30 * time.Second,
	}

	handler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodConnect {
			handleConnectTunnel(w, r, dialFn)
			return
		}
		handleHttpForward(w, r, transport)
	})

	srv := &http.Server{Handler: handler}
	b.forwardServer = srv
	b.forwardAddr = ln.Addr().String()

	go func() {
		_ = srv.Serve(ln)
	}()

	return b.forwardAddr, nil
}

// GetForwardProxyAddr returns 127.0.0.1:<port> when the forward proxy is running.
func (b *Bridge) GetForwardProxyAddr() string {
	b.forwardMu.Lock()
	defer b.forwardMu.Unlock()
	return b.forwardAddr
}

// StopForwardProxy closes the local HTTP/CONNECT forward proxy.
func (b *Bridge) StopForwardProxy() {
	b.forwardMu.Lock()
	srv := b.forwardServer
	b.forwardServer = nil
	b.forwardAddr = ""
	b.forwardMu.Unlock()

	if srv != nil {
		_ = srv.Close()
	}
}

func handleConnectTunnel(w http.ResponseWriter, r *http.Request, dialFn dialContextFunc) {
	targetAddr := strings.TrimSpace(r.Host)
	if targetAddr == "" {
		http.Error(w, "Missing CONNECT target host", http.StatusBadRequest)
		return
	}
	dialCtx, cancel := context.WithTimeout(r.Context(), 10*time.Second)
	targetConn, err := dialFn(dialCtx, "tcp", targetAddr)
	cancel()
	if err != nil {
		http.Error(w, "Tailnet dial failed: "+err.Error(), http.StatusBadGateway)
		return
	}

	hijacker, ok := w.(http.Hijacker)
	if !ok {
		_ = targetConn.Close()
		http.Error(w, "Hijacking not supported", http.StatusInternalServerError)
		return
	}
	clientConn, _, err := hijacker.Hijack()
	if err != nil {
		_ = targetConn.Close()
		return
	}

	_, _ = clientConn.Write([]byte("HTTP/1.1 200 Connection Established\r\n\r\n"))

	go func() {
		defer targetConn.Close()
		defer clientConn.Close()
		done := make(chan struct{}, 2)
		go func() {
			_, _ = io.Copy(targetConn, clientConn)
			done <- struct{}{}
		}()
		go func() {
			_, _ = io.Copy(clientConn, targetConn)
			done <- struct{}{}
		}()
		<-done
	}()
}

func handleHttpForward(w http.ResponseWriter, r *http.Request, transport *http.Transport) {
	outReq := r.Clone(r.Context())
	outReq.RequestURI = ""
	removeHopByHopHeaders(outReq.Header)
	if outReq.URL.Scheme == "" {
		outReq.URL.Scheme = "http"
	}
	if outReq.URL.Host == "" {
		outReq.URL.Host = r.Host
	}

	resp, err := transport.RoundTrip(outReq)
	if err != nil {
		http.Error(w, "Tailnet proxy error: "+err.Error(), http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()

	removeHopByHopHeaders(resp.Header)
	for k, vals := range resp.Header {
		for _, v := range vals {
			w.Header().Add(k, v)
		}
	}
	w.WriteHeader(resp.StatusCode)
	_, _ = io.Copy(w, resp.Body)
}

func removeHopByHopHeaders(h http.Header) {
	for _, key := range []string{
		"Connection",
		"Proxy-Connection",
		"Keep-Alive",
		"Proxy-Authenticate",
		"Proxy-Authorization",
		"Te",
		"Trailer",
		"Transfer-Encoding",
		"Upgrade",
	} {
		h.Del(key)
	}
}
