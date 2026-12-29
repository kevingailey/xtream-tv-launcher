# Xtream TV Launcher

A lean, travel-ready **Android TV / Fire TV Stick** launcher built with Jetpack Compose for TV and Media3 ExoPlayer. Designed for low-RAM devices (tested on Fire TV Stick `AFTMA08C15`, 32-bit `armeabi-v7a`, 1.67 GB RAM) with a Hulu Live TV-inspired UI, embedded Tailscale networking, on-device AI closed captions, a voice assistant harness, live sports overlays, and optional rooted Fire OS optimizations.

## Features

- **Xtream Codes Live TV, Guide & VOD**: Live TV channels with Hulu-style EPG grid, Catch-Up ("Restart Show"), VOD movies and series, Continue Watching, customizable Home rows, tint color, and sidebar branding/icon.
- **Embedded Tailscale (`tsbridge/` Go `tsnet` library)**:
  - No separate Tailscale APK required; includes interactive QR / auth-key sign-in.
  - HTTPS Tailnet Web Portal (`https://<host>.ts.net`), local HTTP/CONNECT forward proxy, Exit Node picker, on-demand Remote ADB (`:5555`), Tailnet service discovery (Channels DVR, Ollama, etc.), multi-room `xtream-*` TV peer control, and Taildrop receiver.
  - Configured with a `24 MiB` Go soft heap cap (`GOGC=50`, `FreeOSMemory()`).
- **On-Device AI Closed Captions**: Sherpa-ONNX streaming ASR (Kroko 65M / Zipformer 20M) + Silero VAD with optional engine preloading, plus a bounded LRU timeline rewind cache (`CaptionTimelineCache`) that replays captions in sync when seeking backwards on VOD/Catch-Up.
- **Voice Assistant & Extensible Harness (26 tools)**:
  - Mix-and-match **OpenAI-compatible API**, **on-device** (Piper TTS + Sherpa-ONNX STT), and **Android system** speech pipelines.
  - `<70 ms` deterministic local fast-path router (`LocalVoiceIntentRouter`) for simple commands (tune channel, previous channel, AI CC on/off, volume/playback, TV power, sleep timer, routines, unpin scores, launch apps).
  - Direct-action LLM short-circuiting, parallel 4-way EPG hydration, cacheable prompt prefix, show reminders, deep-link shortcuts, and **One-Tap TV Routines** (`Bedtime`, `Game Night`, `Morning Mode`, `Quiet Mode`, plus custom JSON macros).
- **Live Sports Suite (ESPN public scoreboard/summary API)**:
  - Persistent scoreboard cache (`sports_scoreboard_cache.json`), Home/Guide score ticker, EPG enrichment, and `● Live Sports` filter.
  - 3-tier active game identification (**EPG / Broadcast**, **Catch-Up**, and **AI CC transcript fallback**), instant HUD stats strip, expandable **Box Score Overlay** (linescores, team comparison, leaders, top players, recent plays, win probability).
  - **Crunch-Time Alerts** (non-focus-stealing toast + jump pill), **HUD Live Sports Switcher**, **Pinned Corner Score Bugs** (up to 2 games, zero second decoder), and AI **"Catch Me Up"** game/show recaps.
- **Offline Web Settings & Remote Control Portal (`:8765` + Tailscale HTTPS)**: Full D-pad remote, assistant chat, channel switcher, network/Tailscale panel, routines runner, and strict **40/40 UI/API settings parity**.
- **Rooted Fire TV Power Tools**: Remote app-button remapper (supports binding Routines), **Turbo Optimize** (AOT `speed` compile, `0.25x` animations, kernel VM tuning, RAM cleanup), reversible safe Amazon bloat/telemetry trim (`17/17` packages), Private DNS ad-blocker, HDMI-CEC power, Hotel Wi-Fi MAC spoofer + saved credential viewer, live screenshots, and thermal/ZRAM health monitoring.

## APK Downloads & Installation

Releases are built and published automatically on every push to `main` via GitHub Actions:

| APK | Target Device |
|---|---|
| `xtream-tv-launcher-v*-armeabi-v7a.apk` | 32-bit Fire TV Sticks (e.g. `AFTMA08C15`) |
| `xtream-tv-launcher-v*-arm64-v8a.apk` | 64-bit Android TV / Google TV / newer Fire TV |
| `xtream-tv-launcher-v*-universal.apk` | Fallback for any ABI |

Install over ADB:

```bash
adb connect <device-ip>:5555
adb -s <device-ip>:5555 install -r xtream-tv-launcher-v1.0.x-armeabi-v7a.apk
adb -s <device-ip>:5555 shell am start -n com.xtreamtv.launcher/.MainActivity
```

## Building & Testing Locally

### Requirements
- JDK 21 (`JAVA_HOME`)
- Android SDK (`compileSdk 35`, `minSdk 26`)
- Optional (only when modifying `tsbridge/`): Go `1.27+`, `gomobile`, Android NDK `27.3.13750724`

### Commands

```bash
# Run Android unit tests (88 tests, including SettingsParityTest 40/40)
./gradlew testDebugUnitTest

# Build R8-minified release APKs (armeabi-v7a, arm64-v8a, universal)
./gradlew assembleRelease

# Run Go bridge tests
cd tsbridge && go test -v ./...

# Rebuild app/libs/tsbridge.aar after editing Go files
bash tsbridge/build_aar.sh
```

## Release Signing (Optional CI Secrets)

If no signing secrets are configured, CI signs release APKs with the standard debug keystore so zero-config builds work out of the box. To sign with your own release keystore (recommended for seamless in-place upgrades across machines), add these GitHub repository secrets:

- `KEYSTORE_BASE64` — base64-encoded `.jks` keystore file
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
