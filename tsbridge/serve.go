package tsbridge

import (
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"strings"
	"time"
)

// StartWebPortalForward exposes the local HTTP Web Control Center (127.0.0.1:localPort)
// over Tailscale on :80 and (when HTTPS certs are available on the tailnet) :443.
// Incoming requests include X-Tailscale-User and X-Tailscale-Node headers from WhoIs.
func (b *Bridge) StartWebPortalForward(localPort int, enableHttps bool) (string, error) {
	if localPort <= 0 || localPort > 65535 {
		return "", fmt.Errorf("invalid localPort: %d", localPort)
	}
	b.mu.Lock()
	srv := b.server
	lc := b.localClient
	b.mu.Unlock()
	if srv == nil || lc == nil {
		return "", errors.New("embedded Tailscale server is not started")
	}

	b.StopWebPortalForward()

	target, err := url.Parse(fmt.Sprintf("http://127.0.0.1:%d", localPort))
	if err != nil {
		return "", err
	}

	rp := &httputil.ReverseProxy{
		FlushInterval: -1,
		Director: func(req *http.Request) {
			req.URL.Scheme = target.Scheme
			req.URL.Host = target.Host
			req.Host = target.Host
			req.Header.Del("X-Tailscale-User")
			req.Header.Del("X-Tailscale-Node")
			if req.RemoteAddr != "" {
				if who, wErr := lc.WhoIs(req.Context(), req.RemoteAddr); wErr == nil && who != nil {
					if who.UserProfile != nil && strings.TrimSpace(who.UserProfile.LoginName) != "" {
						req.Header.Set("X-Tailscale-User", who.UserProfile.LoginName)
					}
					if who.Node != nil && strings.TrimSpace(who.Node.Name) != "" {
						req.Header.Set("X-Tailscale-Node", strings.TrimSuffix(who.Node.Name, "."))
					}
				}
			}
		},
		ErrorHandler: func(w http.ResponseWriter, r *http.Request, proxyErr error) {
			http.Error(w, "Web portal backend error: "+proxyErr.Error(), http.StatusBadGateway)
		},
	}

	b.serveMu.Lock()
	defer b.serveMu.Unlock()

	var httpLn net.Listener
	var tlsLn net.Listener
	var httpSrv *http.Server
	var tlsSrv *http.Server

	if ln, lErr := srv.Listen("tcp", ":80"); lErr == nil {
		httpLn = ln
		httpSrv = &http.Server{Handler: rp}
		go func() {
			_ = httpSrv.Serve(ln)
		}()
	}

	certDomains := srv.CertDomains()
	httpsDomain := ""
	if enableHttps && len(certDomains) > 0 {
		if ln, lErr := srv.ListenTLS("tcp", ":443"); lErr == nil {
			tlsLn = ln
			tlsSrv = &http.Server{Handler: rp}
			httpsDomain = strings.TrimSuffix(certDomains[0], ".")
			go func() {
				_ = tlsSrv.Serve(ln)
			}()
		}
	}

	if httpLn == nil && tlsLn == nil {
		return "", errors.New("could not listen on Tailscale :80 or :443")
	}

	b.webHttpListener = httpLn
	b.webTlsListener = tlsLn
	b.webHttpServer = httpSrv
	b.webTlsServer = tlsSrv

	if httpsDomain != "" {
		b.tailnetWebUrl = "https://" + httpsDomain
	} else {
		host := b.GetSelfDnsName()
		if host == "" {
			b.mu.Lock()
			host = b.lastSelfIp
			b.mu.Unlock()
		}
		if host != "" {
			b.tailnetWebUrl = "http://" + host
		} else {
			b.tailnetWebUrl = ""
		}
	}
	return b.tailnetWebUrl, nil
}

// StopWebPortalForward shuts down the Tailscale HTTP/HTTPS web portal listeners.
func (b *Bridge) StopWebPortalForward() {
	b.serveMu.Lock()
	httpSrv := b.webHttpServer
	tlsSrv := b.webTlsServer
	httpLn := b.webHttpListener
	tlsLn := b.webTlsListener
	b.webHttpServer = nil
	b.webTlsServer = nil
	b.webHttpListener = nil
	b.webTlsListener = nil
	b.tailnetWebUrl = ""
	b.serveMu.Unlock()

	if httpSrv != nil {
		_ = httpSrv.Close()
	}
	if tlsSrv != nil {
		_ = tlsSrv.Close()
	}
	if httpLn != nil {
		_ = httpLn.Close()
	}
	if tlsLn != nil {
		_ = tlsLn.Close()
	}
}

// GetTailnetWebUrl returns the active HTTPS or HTTP tailnet URL for the web control center.
func (b *Bridge) GetTailnetWebUrl() string {
	b.serveMu.Lock()
	defer b.serveMu.Unlock()
	return b.tailnetWebUrl
}

// SetRemoteAdbEnabled starts or stops a TCP forwarder from tsnet :5555 to 127.0.0.1:localAdbPort.
func (b *Bridge) SetRemoteAdbEnabled(enabled bool, localAdbPort int) (string, error) {
	if !enabled {
		b.stopRemoteAdb()
		return "", nil
	}
	if localAdbPort <= 0 || localAdbPort > 65535 {
		localAdbPort = 5555
	}

	b.mu.Lock()
	srv := b.server
	selfIp := b.lastSelfIp
	b.mu.Unlock()
	if srv == nil {
		return "", errors.New("embedded Tailscale server is not started")
	}

	b.stopRemoteAdb()

	ln, err := srv.Listen("tcp", ":5555")
	if err != nil {
		return "", fmt.Errorf("listen tailnet :5555: %w", err)
	}

	host := b.GetSelfDnsName()
	if host == "" {
		host = selfIp
	}
	addr := ""
	if host != "" {
		addr = host + ":5555"
	}

	b.serveMu.Lock()
	b.adbListener = ln
	b.adbAddress = addr
	b.serveMu.Unlock()

	targetAddr := fmt.Sprintf("127.0.0.1:%d", localAdbPort)
	go func() {
		for {
			src, acceptErr := ln.Accept()
			if acceptErr != nil {
				return
			}
			go pipeTcp(src, targetAddr)
		}
	}()

	return addr, nil
}

func (b *Bridge) stopRemoteAdb() {
	b.serveMu.Lock()
	ln := b.adbListener
	b.adbListener = nil
	b.adbAddress = ""
	b.serveMu.Unlock()

	if ln != nil {
		_ = ln.Close()
	}
}

// IsRemoteAdbEnabled reports whether the tailnet ADB bridge listener is active.
func (b *Bridge) IsRemoteAdbEnabled() bool {
	b.serveMu.Lock()
	defer b.serveMu.Unlock()
	return b.adbListener != nil
}

// GetRemoteAdbAddress returns <dns-or-ip>:5555 when remote ADB is active.
func (b *Bridge) GetRemoteAdbAddress() string {
	b.serveMu.Lock()
	defer b.serveMu.Unlock()
	return b.adbAddress
}

func pipeTcp(src net.Conn, targetAddr string) {
	defer src.Close()
	dst, err := net.DialTimeout("tcp", targetAddr, 3*time.Second)
	if err != nil {
		return
	}
	defer dst.Close()

	done := make(chan struct{}, 2)
	go func() {
		_, _ = io.Copy(dst, src)
		done <- struct{}{}
	}()
	go func() {
		_, _ = io.Copy(src, dst)
		done <- struct{}{}
	}()
	<-done
}
