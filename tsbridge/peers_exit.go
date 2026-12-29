package tsbridge

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"runtime/debug"
	"strings"
	"sync"
	"time"

	"tailscale.com/ipn"
)

type ExitNodeDto struct {
	ID       string `json:"id"`
	HostName string `json:"hostName"`
	DNSName  string `json:"dnsName"`
	IP       string `json:"ip"`
	OS       string `json:"os"`
	Online   bool   `json:"online"`
	Active   bool   `json:"active"`
}

type TvPeerDto struct {
	ID       string `json:"id"`
	HostName string `json:"hostName"`
	DNSName  string `json:"dnsName"`
	IP       string `json:"ip"`
	Online   bool   `json:"online"`
	WebURL   string `json:"webUrl"`
}

type ServicePeerDto struct {
	Kind     string `json:"kind"`
	Name     string `json:"name"`
	URL      string `json:"url"`
	HostName string `json:"hostName"`
	DNSName  string `json:"dnsName"`
	Version  string `json:"version,omitempty"`
}

// GetSelfDnsName returns this embedded node's MagicDNS name without trailing dot.
func (b *Bridge) GetSelfDnsName() string {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return ""
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	st, err := lc.StatusWithoutPeers(ctx)
	if err != nil || st == nil || st.Self == nil {
		return ""
	}
	return strings.TrimSuffix(strings.TrimSpace(st.Self.DNSName), ".")
}

// ListExitNodesJson returns a JSON array of peers advertising exit node capability.
func (b *Bridge) ListExitNodesJson() string {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return "[]"
	}
	ctx, cancel := context.WithTimeout(context.Background(), 4*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil || st == nil || len(st.Peer) == 0 {
		return "[]"
	}

	var out []ExitNodeDto
	for _, peer := range st.Peer {
		if peer == nil || !peer.ExitNodeOption {
			continue
		}
		out = append(out, ExitNodeDto{
			ID:       string(peer.ID),
			HostName: peer.HostName,
			DNSName:  strings.TrimSuffix(peer.DNSName, "."),
			IP:       firstIPv4(peer.TailscaleIPs),
			OS:       peer.OS,
			Online:   peer.Online,
			Active:   peer.ExitNode,
		})
	}
	if len(out) == 0 {
		return "[]"
	}
	data, err := json.Marshal(out)
	if err != nil {
		return "[]"
	}
	return string(data)
}

// GetActiveExitNodeId returns the StableNodeID of the currently selected exit node, or "".
func (b *Bridge) GetActiveExitNodeId() string {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return ""
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil || st == nil {
		return ""
	}
	for _, peer := range st.Peer {
		if peer != nil && peer.ExitNode {
			return string(peer.ID)
		}
	}
	return ""
}

// SetExitNode enables or clears the active Tailscale exit node by StableNodeID, IP, hostname, or DNS name.
func (b *Bridge) SetExitNode(nodeIdOrIp string) error {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return errors.New("embedded Tailscale server is not started")
	}

	ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
	defer cancel()

	target := strings.TrimSpace(nodeIdOrIp)
	lower := strings.ToLower(target)
	if target == "" || lower == "off" || lower == "none" {
		_, err := lc.EditPrefs(ctx, &ipn.MaskedPrefs{
			Prefs:         ipn.Prefs{},
			ExitNodeIDSet: true,
			ExitNodeIPSet: true,
		})
		return err
	}

	st, err := lc.Status(ctx)
	if err != nil || st == nil {
		return fmt.Errorf("fetch tailnet status: %w", err)
	}
	for _, peer := range st.Peer {
		if peer == nil || !peer.ExitNodeOption {
			continue
		}
		dnsClean := strings.TrimSuffix(peer.DNSName, ".")
		ip := firstIPv4(peer.TailscaleIPs)
		if string(peer.ID) == target ||
			strings.EqualFold(peer.HostName, target) ||
			strings.EqualFold(dnsClean, target) ||
			ip == target {
			_, editErr := lc.EditPrefs(ctx, &ipn.MaskedPrefs{
				Prefs: ipn.Prefs{
					ExitNodeID:             peer.ID,
					ExitNodeAllowLANAccess: true,
				},
				ExitNodeIDSet:             true,
				ExitNodeAllowLANAccessSet: true,
			})
			return editErr
		}
	}
	return fmt.Errorf("exit node not found: %q", target)
}

// ListXtreamTvPeersJson returns other online/offline peers whose hostname starts with "xtream-".
func (b *Bridge) ListXtreamTvPeersJson() string {
	b.mu.Lock()
	lc := b.localClient
	b.mu.Unlock()
	if lc == nil {
		return "[]"
	}
	ctx, cancel := context.WithTimeout(context.Background(), 4*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil || st == nil || len(st.Peer) == 0 {
		return "[]"
	}

	var out []TvPeerDto
	for _, peer := range st.Peer {
		if peer == nil {
			continue
		}
		if !strings.HasPrefix(strings.ToLower(peer.HostName), "xtream-") {
			continue
		}
		ip := firstIPv4(peer.TailscaleIPs)
		dnsClean := strings.TrimSuffix(peer.DNSName, ".")
		webHost := dnsClean
		if webHost == "" {
			webHost = ip
		}
		webUrl := ""
		if webHost != "" {
			webUrl = "http://" + webHost
		}
		out = append(out, TvPeerDto{
			ID:       string(peer.ID),
			HostName: peer.HostName,
			DNSName:  dnsClean,
			IP:       ip,
			Online:   peer.Online,
			WebURL:   webUrl,
		})
	}
	if len(out) == 0 {
		return "[]"
	}
	data, err := json.Marshal(out)
	if err != nil {
		return "[]"
	}
	return string(data)
}

// DiscoverServicesJson probes online tailnet peers concurrently for Channels DVR, Plex,
// Jellyfin, Ollama, and OpenAI-compatible LLM endpoints.
func (b *Bridge) DiscoverServicesJson(timeoutMs int) string {
	defer func() { go debug.FreeOSMemory() }()
	b.mu.Lock()
	srv := b.server
	lc := b.localClient
	b.mu.Unlock()
	if srv == nil || lc == nil {
		return "[]"
	}
	if timeoutMs <= 0 {
		timeoutMs = 2500
	}
	timeout := time.Duration(timeoutMs) * time.Millisecond

	ctx, cancel := context.WithTimeout(context.Background(), timeout+800*time.Millisecond)
	defer cancel()

	st, err := lc.Status(ctx)
	if err != nil || st == nil || len(st.Peer) == 0 {
		return "[]"
	}

	client := &http.Client{
		Transport: srv.HTTPClient().Transport,
		Timeout:   timeout,
	}

	type probeSpec struct {
		kind     string
		name     string
		port     string
		path     string
		urlSuffix string
		validate func([]byte) (string, bool)
	}
	specs := []probeSpec{
		{"channels", "Channels DVR", "8089", "/status", "", validateChannelsStatusJson},
		{"plex", "Plex Media Server", "32400", "/identity", "", validatePlexIdentity},
		{"jellyfin", "Jellyfin", "8096", "/System/Info/Public", "", validateJellyfinInfo},
		{"ollama", "Ollama LLM", "11434", "/v1/models", "/v1", validateOpenAiModels},
		{"openai", "OpenAI-Compatible LLM", "8000", "/v1/models", "/v1", validateOpenAiModels},
	}

	var (
		wg      sync.WaitGroup
		mu      sync.Mutex
		results []ServicePeerDto
	)

	for _, peer := range st.Peer {
		if peer == nil || !peer.Online {
			continue
		}
		ip := firstIPv4(peer.TailscaleIPs)
		if ip == "" {
			continue
		}
		hostName := peer.HostName
		dnsName := strings.TrimSuffix(peer.DNSName, ".")

		for _, spec := range specs {
			spec := spec
			wg.Add(1)
			go func() {
				defer wg.Done()
				baseUrl := "http://" + ip + ":" + spec.port
				reqCtx, reqCancel := context.WithTimeout(ctx, timeout)
				defer reqCancel()

				req, reqErr := http.NewRequestWithContext(reqCtx, http.MethodGet, baseUrl+spec.path, nil)
				if reqErr != nil {
					return
				}
				resp, respErr := client.Do(req)
				if respErr != nil {
					return
				}
				defer resp.Body.Close()

				if resp.StatusCode < 200 || resp.StatusCode >= 300 {
					return
				}
				body, readErr := io.ReadAll(io.LimitReader(resp.Body, 128*1024))
				if readErr != nil {
					return
				}
				ver, ok := spec.validate(body)
				if !ok {
					return
				}
				mu.Lock()
				results = append(results, ServicePeerDto{
					Kind:     spec.kind,
					Name:     spec.name,
					URL:      baseUrl + spec.urlSuffix,
					HostName: hostName,
					DNSName:  dnsName,
					Version:  ver,
				})
				mu.Unlock()
			}()
		}
	}

	wg.Wait()
	if len(results) == 0 {
		return "[]"
	}
	encoded, err := json.Marshal(results)
	if err != nil {
		return "[]"
	}
	return string(encoded)
}

func validatePlexIdentity(body []byte) (string, bool) {
	text := string(body)
	if !strings.Contains(text, "MediaContainer") && !strings.Contains(text, "machineIdentifier") {
		return "", false
	}
	return extractXmlAttr(text, "version"), true
}

func extractXmlAttr(xml string, attr string) string {
	marker := attr + `="`
	idx := strings.Index(xml, marker)
	if idx < 0 {
		return ""
	}
	rest := xml[idx+len(marker):]
	end := strings.IndexByte(rest, '"')
	if end < 0 {
		return ""
	}
	return rest[:end]
}

func validateJellyfinInfo(body []byte) (string, bool) {
	var payload struct {
		ServerName string `json:"ServerName"`
		Version    string `json:"Version"`
		ProductName string `json:"ProductName"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		return "", false
	}
	if strings.TrimSpace(payload.Version) == "" && strings.TrimSpace(payload.ServerName) == "" {
		return "", false
	}
	return payload.Version, true
}

func validateOpenAiModels(body []byte) (string, bool) {
	var payload struct {
		Data []struct {
			ID string `json:"id"`
		} `json:"data"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		return "", false
	}
	if len(payload.Data) == 0 {
		return "", false
	}
	return fmt.Sprintf("%d models", len(payload.Data)), true
}
