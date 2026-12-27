package tsbridge

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"sync"
	"time"
)

type DiscoveredPeer struct {
	URL      string `json:"url"`
	HostName string `json:"hostName"`
	DNSName  string `json:"dnsName"`
	Version  string `json:"version,omitempty"`
}

type dvrStatusPayload struct {
	Version   string `json:"version"`
	OS        string `json:"os"`
	Arch      string `json:"arch"`
	StartTime string `json:"start_time"`
}

// DiscoverChannelsPeers inspects all online Tailscale peers and probes port 8089 /status
// via the embedded tsnet HTTP client, returning a JSON array of matching Channels DVR servers.
func (b *Bridge) DiscoverChannelsPeers(timeoutMs int) string {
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

	ctx, cancel := context.WithTimeout(context.Background(), timeout+500*time.Millisecond)
	defer cancel()

	status, err := lc.Status(ctx)
	if err != nil || status == nil || len(status.Peer) == 0 {
		return "[]"
	}

	client := &http.Client{
		Transport: srv.HTTPClient().Transport,
		Timeout:   timeout,
	}

	var (
		wg      sync.WaitGroup
		mu      sync.Mutex
		results []DiscoveredPeer
	)

	for _, peer := range status.Peer {
		if peer == nil || !peer.Online {
			continue
		}
		peerIp := firstIPv4(peer.TailscaleIPs)
		if peerIp == "" {
			continue
		}
		baseUrl := "http://" + peerIp + ":8089"
		hostName := peer.HostName
		dnsName := strings.TrimSuffix(peer.DNSName, ".")

		wg.Add(1)
		go func() {
			defer wg.Done()
			reqCtx, reqCancel := context.WithTimeout(ctx, timeout)
			defer reqCancel()

			req, reqErr := http.NewRequestWithContext(reqCtx, http.MethodGet, baseUrl+"/status", nil)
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
			version, ok := validateChannelsStatusJson(body)
			if !ok {
				return
			}

			mu.Lock()
			results = append(results, DiscoveredPeer{
				URL:      baseUrl,
				HostName: hostName,
				DNSName:  dnsName,
				Version:  version,
			})
			mu.Unlock()
		}()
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

func validateChannelsStatusJson(body []byte) (string, bool) {
	if len(body) == 0 {
		return "", false
	}
	var parsed dvrStatusPayload
	if err := json.Unmarshal(body, &parsed); err != nil {
		return "", false
	}
	if strings.TrimSpace(parsed.Version) == "" {
		return "", false
	}
	if parsed.OS == "" && parsed.Arch == "" && parsed.StartTime == "" {
		return "", false
	}
	return parsed.Version, true
}
