package tsbridge

import (
	"context"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/netip"
	"os"
	"path/filepath"
	"runtime/debug"
	"strconv"
	"strings"
	"sync"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/ipn"
	"tailscale.com/ipn/ipnstate"
	"tailscale.com/net/netmon"
	"tailscale.com/tsnet"
)

// InterfaceLister supplies Android network interface metadata across gomobile.
// Expected line format (one interface per line):
// name|index|mtu|up(0/1)|loopback(0/1)|multicast(0/1)|cidr1,cidr2,...
type InterfaceLister interface {
	ListInterfaces() string
}

// StateListener receives embedded Tailscale lifecycle updates in Kotlin/Java.
type StateListener interface {
	OnStateChanged(state string, authUrl string, selfIp string, tailnetName string, errorMsg string)
}

const (
	StateStopped    = "Stopped"
	StateStarting   = "Starting"
	StateNeedsLogin = "NeedsLogin"
	StateRunning    = "Running"
	StateError      = "Error"
)

var (
	initHooksOnce   sync.Once
	initMemOnce     sync.Once
	ifaceListerMu   sync.RWMutex
	globalIfaceList InterfaceLister

	dnsMu      sync.RWMutex
	dnsServers = []string{"1.1.1.1:53", "8.8.8.8:53"}
)

const goSoftMemoryLimitBytes = 24 << 20 // 24 MiB soft heap cap for 1.67 GB RAM Fire TV Stick

func configureGoMemoryBudget() {
	initMemOnce.Do(func() {
		debug.SetGCPercent(50)
		debug.SetMemoryLimit(goSoftMemoryLimitBytes)
	})
}

// RegisterInterfaceLister registers an Android InterfaceLister for netmon
// to avoid netlink permission denied errors on Android 11+ SELinux.
func RegisterInterfaceLister(lister InterfaceLister) {
	ifaceListerMu.Lock()
	globalIfaceList = lister
	ifaceListerMu.Unlock()

	initHooksOnce.Do(func() {
		netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) {
			ifaceListerMu.RLock()
			current := globalIfaceList
			ifaceListerMu.RUnlock()

			if current == nil {
				return defaultFallbackInterfaces(), nil
			}
			parsed := parseInterfaceRecords(current.ListInterfaces())
			if len(parsed) == 0 {
				return defaultFallbackInterfaces(), nil
			}
			return parsed, nil
		})
	})
}

// SetDnsServers configures DNS servers used by Go's PreferGo resolver on Android.
func SetDnsServers(csv string) {
	parsed := parseDnsServerList(csv)
	dnsMu.Lock()
	dnsServers = parsed
	dnsMu.Unlock()

	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			dnsMu.RLock()
			servers := append([]string(nil), dnsServers...)
			dnsMu.RUnlock()

			dialer := &net.Dialer{Timeout: 3 * time.Second}
			var lastErr error
			proto := "udp"
			if strings.HasPrefix(network, "tcp") {
				proto = "tcp"
			}
			for _, addr := range servers {
				conn, err := dialer.DialContext(ctx, proto, addr)
				if err == nil {
					return conn, nil
				}
				lastErr = err
			}
			if lastErr == nil {
				lastErr = errors.New("no DNS servers configured")
			}
			return nil, lastErr
		},
	}
}

func parseDnsServerList(csv string) []string {
	seen := make(map[string]struct{})
	var out []string
	addAddr := func(raw string) {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			return
		}
		if _, _, err := net.SplitHostPort(trimmed); err != nil {
			if ip := net.ParseIP(trimmed); ip != nil {
				trimmed = net.JoinHostPort(ip.String(), "53")
			} else {
				trimmed = trimmed + ":53"
			}
		}
		if _, exists := seen[trimmed]; !exists {
			seen[trimmed] = struct{}{}
			out = append(out, trimmed)
		}
	}

	for _, part := range strings.Split(csv, ",") {
		addAddr(part)
	}
	addAddr("1.1.1.1:53")
	addAddr("8.8.8.8:53")
	return out
}

func parseInterfaceRecords(raw string) []netmon.Interface {
	lines := strings.Split(raw, "\n")
	var result []netmon.Interface
	for _, line := range lines {
		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}
		fields := strings.Split(line, "|")
		if len(fields) < 7 {
			continue
		}
		name := strings.TrimSpace(fields[0])
		if name == "" {
			continue
		}
		idx, err := strconv.Atoi(strings.TrimSpace(fields[1]))
		if err != nil || idx <= 0 {
			idx = len(result) + 1
		}
		mtu, err := strconv.Atoi(strings.TrimSpace(fields[2]))
		if err != nil || mtu <= 0 {
			mtu = 1500
		}

		var flags net.Flags
		if strings.TrimSpace(fields[3]) == "1" {
			flags |= net.FlagUp | net.FlagRunning
		}
		if strings.TrimSpace(fields[4]) == "1" {
			flags |= net.FlagLoopback
		}
		if strings.TrimSpace(fields[5]) == "1" {
			flags |= net.FlagMulticast
		}

		var addrs []net.Addr
		for _, cidr := range strings.Split(fields[6], ",") {
			cidr = strings.TrimSpace(cidr)
			if cidr == "" {
				continue
			}
			ip, ipNet, err := net.ParseCIDR(cidr)
			if err != nil {
				continue
			}
			addrs = append(addrs, &net.IPNet{
				IP:   ip,
				Mask: ipNet.Mask,
			})
		}

		if addrs == nil {
			addrs = []net.Addr{}
		}

		iface := &net.Interface{
			Index: idx,
			MTU:   mtu,
			Name:  name,
			Flags: flags,
		}
		result = append(result, netmon.Interface{
			Interface: iface,
			AltAddrs:  addrs,
		})
	}
	return result
}

func defaultFallbackInterfaces() []netmon.Interface {
	return []netmon.Interface{
		{
			Interface: &net.Interface{
				Index: 1,
				MTU:   65536,
				Name:  "lo",
				Flags: net.FlagUp | net.FlagLoopback | net.FlagRunning,
			},
			AltAddrs: []net.Addr{
				&net.IPNet{IP: net.IPv4(127, 0, 0, 1), Mask: net.CIDRMask(8, 32)},
			},
		},
	}
}

// Bridge manages an embedded tsnet node, interactive login, peer discovery, and loopback proxy.
type Bridge struct {
	mu          sync.Mutex
	stateDir    string
	hostname    string
	authKey     string
	listener    StateListener
	server      *tsnet.Server
	localClient *local.Client
	cancel      context.CancelFunc
	running     bool

	lastState   string
	lastAuthUrl string
	lastSelfIp  string
	lastTailnet string

	proxyMu     sync.Mutex
	proxyServer *http.Server
	proxyAddr   string
	upstreamUrl string

	forwardMu     sync.Mutex
	forwardServer *http.Server
	forwardAddr   string

	serveMu         sync.Mutex
	webHttpListener net.Listener
	webTlsListener  net.Listener
	webHttpServer   *http.Server
	webTlsServer    *http.Server
	tailnetWebUrl   string
	adbListener     net.Listener
	adbAddress      string
}

// NewBridge constructs a new embedded Tailscale Bridge instance.
func NewBridge(stateDir string, hostname string, authKey string, listener StateListener) (*Bridge, error) {
	configureGoMemoryBudget()
	if strings.TrimSpace(stateDir) == "" {
		return nil, errors.New("stateDir cannot be empty")
	}
	if err := os.MkdirAll(stateDir, 0o700); err != nil {
		return nil, fmt.Errorf("create stateDir: %w", err)
	}
	logsDir := filepath.Join(stateDir, "logs")
	tmpDir := filepath.Join(stateDir, "tmp")
	if err := os.MkdirAll(logsDir, 0o700); err != nil {
		return nil, fmt.Errorf("create logsDir: %w", err)
	}
	if err := os.MkdirAll(tmpDir, 0o700); err != nil {
		return nil, fmt.Errorf("create tmpDir: %w", err)
	}
	_ = os.Setenv("TS_LOGS_DIR", logsDir)
	_ = os.Setenv("TMPDIR", tmpDir)
	_ = os.Setenv("HOME", stateDir)
	_ = os.Setenv("XDG_CONFIG_HOME", stateDir)
	_ = os.Setenv("XDG_CACHE_HOME", stateDir)
	_ = os.Setenv("TS_NO_LOGS_NO_SUPPORT", "true")
	if strings.TrimSpace(hostname) == "" {
		hostname = "channels-tv-launcher"
	}
	// Ensure netmon interface getter & Go DNS resolver hooks are registered even if Kotlin
	// only passed SetDnsServers / RegisterInterfaceLister later or not yet.
	initHooksOnce.Do(func() {
		netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) {
			ifaceListerMu.RLock()
			current := globalIfaceList
			ifaceListerMu.RUnlock()
			if current == nil {
				return defaultFallbackInterfaces(), nil
			}
			parsed := parseInterfaceRecords(current.ListInterfaces())
			if len(parsed) == 0 {
				return defaultFallbackInterfaces(), nil
			}
			return parsed, nil
		})
	})

	return &Bridge{
		stateDir:  stateDir,
		hostname:  hostname,
		authKey:   strings.TrimSpace(authKey),
		listener:  listener,
		lastState: StateStopped,
	}, nil
}

// HasSavedState reports whether tailscaled state exists in stateDir.
func (b *Bridge) HasSavedState() bool {
	info, err := os.Stat(filepath.Join(b.stateDir, "tailscaled.state"))
	return err == nil && info.Size() > 16
}

// Start boots the embedded tsnet server asynchronously and watches state changes.
func (b *Bridge) Start() error {
	b.mu.Lock()
	if b.running {
		b.mu.Unlock()
		return nil
	}

	srv := &tsnet.Server{
		Dir:      b.stateDir,
		Hostname: b.hostname,
		AuthKey:  b.authKey,
	}
	ctx, cancel := context.WithCancel(context.Background())
	b.server = srv
	b.cancel = cancel
	b.running = true
	b.lastState = StateStarting
	b.mu.Unlock()

	b.notify(StateStarting, "", "", "", "")

	go b.runLoop(ctx, srv)
	return nil
}

// SetAuthKeyAndStart restarts the bridge with a pre-auth key.
func (b *Bridge) SetAuthKeyAndStart(authKey string) error {
	b.Stop()
	b.mu.Lock()
	b.authKey = strings.TrimSpace(authKey)
	b.mu.Unlock()
	return b.Start()
}

// StartLoginInteractive asks the embedded Tailscale backend for a fresh login URL.
func (b *Bridge) StartLoginInteractive() error {
	b.mu.Lock()
	lc := b.localClient
	running := b.running
	b.mu.Unlock()

	if !running || lc == nil {
		if err := b.Start(); err != nil {
			return err
		}
		// Give runLoop a short moment to initialize localClient; runLoop also
		// automatically triggers StartLoginInteractive on NeedsLogin.
		return nil
	}

	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	return lc.StartLoginInteractive(ctx)
}

// Logout logs out the embedded Tailscale node and stops it.
func (b *Bridge) Logout() error {
	b.mu.Lock()
	lc := b.localClient
	b.authKey = ""
	b.mu.Unlock()

	var logoutErr error
	if lc != nil {
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		logoutErr = lc.Logout(ctx)
		cancel()
	}

	b.Stop()
	_ = os.Remove(filepath.Join(b.stateDir, "tailscaled.state"))
	return logoutErr
}

// Stop shuts down the embedded tsnet server and all proxies/listeners.
func (b *Bridge) Stop() {
	b.closeProxy()
	b.StopForwardProxy()
	b.StopWebPortalForward()
	b.stopRemoteAdb()

	b.mu.Lock()
	cancel := b.cancel
	srv := b.server
	b.cancel = nil
	b.server = nil
	b.localClient = nil
	b.running = false
	b.lastAuthUrl = ""
	b.lastSelfIp = ""
	b.lastTailnet = ""
	b.lastState = StateStopped
	b.mu.Unlock()

	if cancel != nil {
		cancel()
	}
	if srv != nil {
		_ = srv.Close()
	}
	debug.FreeOSMemory()
	b.notify(StateStopped, "", "", "", "")
}

func (b *Bridge) runLoop(ctx context.Context, srv *tsnet.Server) {
	if err := srv.Start(); err != nil {
		if ctx.Err() == nil {
			b.handleError(fmt.Sprintf("tsnet start failed: %v", err))
		}
		return
	}

	lc, err := srv.LocalClient()
	if err != nil {
		if ctx.Err() == nil {
			b.handleError(fmt.Sprintf("local client failed: %v", err))
		}
		return
	}

	b.mu.Lock()
	if b.server != srv || ctx.Err() != nil {
		b.mu.Unlock()
		return
	}
	b.localClient = lc
	b.mu.Unlock()

	watcher, err := lc.WatchIPNBus(ctx, ipn.NotifyInitialState)
	if err != nil {
		if ctx.Err() == nil {
			b.handleError(fmt.Sprintf("watch IPN bus failed: %v", err))
		}
		return
	}
	defer watcher.Close()

	requestedInteractiveLogin := false

	// Emit current snapshot immediately if available.
	if st, err := lc.StatusWithoutPeers(ctx); err == nil && st != nil {
		b.applyStatusSnapshot(ctx, lc, st.BackendState, st.AuthURL, st.TailscaleIPs, tailnetNameFromStatus(st.CurrentTailnet), &requestedInteractiveLogin)
	}

	for {
		n, err := watcher.Next()
		if err != nil {
			if ctx.Err() == nil {
				b.handleError(fmt.Sprintf("IPN watcher error: %v", err))
			}
			return
		}

		b.mu.Lock()
		stateStr := b.lastState
		authUrl := b.lastAuthUrl
		selfIp := b.lastSelfIp
		tailnet := b.lastTailnet
		b.mu.Unlock()

		if n.BrowseToURL != nil && *n.BrowseToURL != "" {
			authUrl = *n.BrowseToURL
			stateStr = StateNeedsLogin
		}

		if n.State != nil {
			switch *n.State {
			case ipn.NeedsLogin:
				stateStr = StateNeedsLogin
				if authUrl == "" && !requestedInteractiveLogin && b.authKey == "" {
					requestedInteractiveLogin = true
					go func() {
						loginCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
						defer cancel()
						_ = lc.StartLoginInteractive(loginCtx)
					}()
				}
			case ipn.NeedsMachineAuth:
				stateStr = StateNeedsLogin
			case ipn.Starting, ipn.NoState:
				stateStr = StateStarting
			case ipn.Running:
				stateStr = StateRunning
				authUrl = ""
				requestedInteractiveLogin = false
				if st, sErr := lc.StatusWithoutPeers(ctx); sErr == nil && st != nil {
					if ip := firstIPv4(st.TailscaleIPs); ip != "" {
						selfIp = ip
					}
					if tn := tailnetNameFromStatus(st.CurrentTailnet); tn != "" {
						tailnet = tn
					}
				}
				go debug.FreeOSMemory()
			case ipn.Stopped:
				stateStr = StateStopped
			}
		}

		b.mu.Lock()
		b.lastState = stateStr
		b.lastAuthUrl = authUrl
		b.lastSelfIp = selfIp
		b.lastTailnet = tailnet
		b.mu.Unlock()

		b.notify(stateStr, authUrl, selfIp, tailnet, "")
	}
}

func (b *Bridge) applyStatusSnapshot(
	ctx context.Context,
	lc *local.Client,
	backendState string,
	authUrl string,
	ips []netip.Addr,
	tailnet string,
	requestedLogin *bool,
) {
	mapped := StateStarting
	switch backendState {
	case "Running":
		mapped = StateRunning
		authUrl = ""
	case "NeedsLogin", "NeedsMachineAuth":
		mapped = StateNeedsLogin
		if authUrl == "" && !*requestedLogin && b.authKey == "" {
			*requestedLogin = true
			go func() {
				loginCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
				defer cancel()
				_ = lc.StartLoginInteractive(loginCtx)
			}()
		}
	case "Stopped":
		mapped = StateStopped
	}
	selfIp := firstIPv4(ips)

	b.mu.Lock()
	b.lastState = mapped
	if authUrl != "" {
		b.lastAuthUrl = authUrl
	}
	if selfIp != "" {
		b.lastSelfIp = selfIp
	}
	if tailnet != "" {
		b.lastTailnet = tailnet
	}
	b.mu.Unlock()

	b.notify(mapped, b.lastAuthUrl, b.lastSelfIp, b.lastTailnet, "")
}

func (b *Bridge) handleError(msg string) {
	b.mu.Lock()
	b.running = false
	b.lastState = StateError
	b.mu.Unlock()
	b.notify(StateError, "", "", "", msg)
}

func (b *Bridge) notify(state, authUrl, selfIp, tailnet, errMsg string) {
	if b.listener != nil {
		b.listener.OnStateChanged(state, authUrl, selfIp, tailnet, errMsg)
	}
}

func firstIPv4(ips []netip.Addr) string {
	for _, addr := range ips {
		if addr.Is4() {
			return addr.String()
		}
	}
	if len(ips) > 0 {
		return ips[0].String()
	}
	return ""
}

func tailnetNameFromStatus(ts *ipnstate.TailnetStatus) string {
	if ts == nil {
		return ""
	}
	if strings.TrimSpace(ts.MagicDNSSuffix) != "" {
		return strings.TrimSuffix(strings.TrimSpace(ts.MagicDNSSuffix), ".")
	}
	return strings.TrimSpace(ts.Name)
}
