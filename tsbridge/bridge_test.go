package tsbridge

import (
	"bufio"
	"context"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"strings"
	"testing"
)

func TestParseInterfaceRecords(t *testing.T) {
	raw := "lo|1|65536|1|1|0|127.0.0.1/8\nwlan0|4|1500|1|0|1|192.168.0.64/24,fe80::1/64\n"
	ifaces := parseInterfaceRecords(raw)
	if len(ifaces) != 2 {
		t.Fatalf("expected 2 interfaces, got %d", len(ifaces))
	}
	if ifaces[0].Name != "lo" || !ifaces[0].IsLoopback() || !ifaces[0].IsUp() {
		t.Fatalf("unexpected loopback interface: %+v", ifaces[0])
	}
	if ifaces[1].Name != "wlan0" || ifaces[1].MTU != 1500 {
		t.Fatalf("unexpected wlan0 interface: %+v", ifaces[1])
	}
	addrs, err := ifaces[1].Addrs()
	if err != nil || len(addrs) != 2 {
		t.Fatalf("expected 2 AltAddrs, got %d, err=%v", len(addrs), err)
	}
}

func TestParseDnsServerList(t *testing.T) {
	servers := parseDnsServerList("192.168.0.1, 8.8.4.4:53, 1.1.1.1")
	if len(servers) < 3 {
		t.Fatalf("expected >= 3 servers, got %v", servers)
	}
	if servers[0] != "192.168.0.1:53" {
		t.Fatalf("expected 192.168.0.1:53 first, got %s", servers[0])
	}
	if servers[1] != "8.8.4.4:53" {
		t.Fatalf("expected 8.8.4.4:53 second, got %s", servers[1])
	}
}

func TestLoopbackProxyForwardsAndRewritesM3u8(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/status":
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"version":"2026.12.01","os":"linux","arch":"amd64"}`))
		case "/devices/ANY/channels.m3u":
			w.Header().Set("Content-Type", "audio/x-mpegurl")
			_, _ = w.Write([]byte("#EXTM3U\n#EXTINF:-1,CBS\nhttp://" + r.Host + "/devices/ANY/channels/2.1/stream.mpg\n"))
		default:
			http.NotFound(w, r)
		}
	}))
	defer upstream.Close()

	bridge, err := NewBridge(t.TempDir(), "test-tv", "", nil)
	if err != nil {
		t.Fatalf("NewBridge failed: %v", err)
	}
	defer bridge.closeProxy()
	defer os.Unsetenv("TMPDIR")

	localBase, err := bridge.ensureProxyWithTransport(upstream.URL, http.DefaultTransport)
	if err != nil {
		t.Fatalf("ensureProxyWithTransport failed: %v", err)
	}

	resp, err := http.Get(localBase + "/devices/ANY/channels.m3u")
	if err != nil {
		t.Fatalf("GET m3u via proxy failed: %v", err)
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatalf("ReadAll failed: %v", err)
	}
	text := string(body)
	if !strings.Contains(text, localBase+"/devices/ANY/channels/2.1/stream.mpg") {
		t.Fatalf("expected playlist URL rewritten to %s, got:\n%s", localBase, text)
	}
	if strings.Contains(text, upstream.URL) {
		t.Fatalf("expected upstream URL %s to be rewritten, got:\n%s", upstream.URL, text)
	}
}

func TestValidateChannelsStatusJson(t *testing.T) {
	if ver, ok := validateChannelsStatusJson([]byte(`{"version":"2026.01.01","os":"darwin","arch":"arm64"}`)); !ok || ver != "2026.01.01" {
		t.Fatalf("expected valid Channels status, got ok=%v ver=%q", ok, ver)
	}
	if _, ok := validateChannelsStatusJson([]byte(`{"status":"ok"}`)); ok {
		t.Fatalf("expected non-Channels status JSON to be rejected")
	}
}

func TestForwardProxyHttpAndConnect(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("hello-tailnet"))
	}))
	defer upstream.Close()

	bridge, err := NewBridge(t.TempDir(), "test-tv", "", nil)
	if err != nil {
		t.Fatalf("NewBridge failed: %v", err)
	}
	defer bridge.StopForwardProxy()

	proxyAddr, err := bridge.startForwardProxyWithDialer(func(ctx context.Context, network, addr string) (net.Conn, error) {
		var d net.Dialer
		return d.DialContext(ctx, network, addr)
	})
	if err != nil {
		t.Fatalf("startForwardProxyWithDialer failed: %v", err)
	}

	proxyUrl, _ := url.Parse("http://" + proxyAddr)
	client := &http.Client{Transport: &http.Transport{Proxy: http.ProxyURL(proxyUrl)}}
	resp, err := client.Get(upstream.URL + "/ping")
	if err != nil {
		t.Fatalf("HTTP GET via forward proxy failed: %v", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	if string(body) != "hello-tailnet" {
		t.Fatalf("expected hello-tailnet, got %q", string(body))
	}

	// CONNECT tunnel
	upUrl, _ := url.Parse(upstream.URL)
	conn, err := net.Dial("tcp", proxyAddr)
	if err != nil {
		t.Fatalf("dial proxy failed: %v", err)
	}
	defer conn.Close()
	_, _ = conn.Write([]byte("CONNECT " + upUrl.Host + " HTTP/1.1\r\nHost: " + upUrl.Host + "\r\n\r\n"))
	br := bufio.NewReader(conn)
	statusLine, err := br.ReadString('\n')
	if err != nil || !strings.Contains(statusLine, "200") {
		t.Fatalf("expected 200 Connection Established, got %q err=%v", statusLine, err)
	}
	_, _ = br.ReadString('\n') // blank line
	_, _ = conn.Write([]byte("GET /ping HTTP/1.1\r\nHost: " + upUrl.Host + "\r\nConnection: close\r\n\r\n"))
	tunBody, _ := io.ReadAll(br)
	if !strings.Contains(string(tunBody), "hello-tailnet") {
		t.Fatalf("expected tunneled response containing hello-tailnet, got %q", string(tunBody))
	}
}

func TestSanitizeTaildropAndServiceValidators(t *testing.T) {
	if name, ok := sanitizeTaildropName("backup.json"); !ok || name != "backup.json" {
		t.Fatalf("expected backup.json valid")
	}
	for _, bad := range []string{"", ".", "..", "../evil.apk", "dir/file.json", `a\b.apk`} {
		if _, ok := sanitizeTaildropName(bad); ok {
			t.Fatalf("expected %q to be rejected", bad)
		}
	}
	if ver, ok := validatePlexIdentity([]byte(`<MediaContainer machineIdentifier="abc" version="1.41.0"/>`)); !ok || ver != "1.41.0" {
		t.Fatalf("expected valid plex identity, got ok=%v ver=%q", ok, ver)
	}
	if ver, ok := validateJellyfinInfo([]byte(`{"ServerName":"HomeJF","Version":"10.9.11"}`)); !ok || ver != "10.9.11" {
		t.Fatalf("expected valid jellyfin info, got ok=%v ver=%q", ok, ver)
	}
	if ver, ok := validateOpenAiModels([]byte(`{"data":[{"id":"llama3"}]}`)); !ok || ver != "1 models" {
		t.Fatalf("expected valid openai models, got ok=%v ver=%q", ok, ver)
	}
	if _, ok := validateOpenAiModels([]byte(`{"data":[]}`)); ok {
		t.Fatalf("expected empty models list rejected")
	}
}
