# AGENTS.md

Guidelines for AI coding agents working in `xtream-tv-launcher`.

## Architecture

- **Android app** (`app/src/main/java/com/xtreamtv/launcher/`):
  - `MainActivity.kt` — Coil `ImageLoader` setup, lifecycle hooks, Compose host, overlays.
  - `ui/LauncherUiState.kt` — `@Immutable` UI state with `by lazy` memoized derived lists.
  - `ui/LauncherViewModel.kt` — Central state orchestrator, catalog/EPG hydration, sports refresher, assistant/web/root callbacks.
  - `ui/screens/` — `LauncherHomeScreen.kt`, `LiveTvGuidePane.kt`, `FullscreenPlayerOverlay.kt`, `SettingsOverlay.kt`, `VoiceAssistantOverlay.kt`, `TailscaleOverlay.kt`, `WifiOverlay.kt`.
  - `data/model/Models.kt` — `@Immutable` core data models and `LauncherSettings`.
  - `data/settings/` — `SettingsSchema.kt` (single source of truth), `SettingsRepository.kt`.
  - `data/web/` — `LocalWebSettingsServer.kt` (embedded HTTP API `:8765`), `WebSettingsHtml.kt` (offline SPA UI).
  - `data/assistant/` — `AssistantHarness.kt` (26 tools), `LocalVoiceIntentRouter.kt` (`<70 ms` fast-path), `OpenAiAssistantClient.kt`, `LocalTtsEngine.kt`, `LocalSttTranscriber.kt`, `SystemSpeechPipeline.kt`, `ShowReminderStore.kt`.
  - `data/captions/` — `OnDeviceCaptionEngine.kt`, `CaptionTranscriptBuffer.kt` (10-min rolling window), `CaptionTimelineCache.kt` (seekable rewind cache).
  - `data/harness/` — `LiveSportsClient.kt`, `LiveSportsRepository.kt`, `CatchMeUpService.kt`, `TvRoutineStore.kt`, `HarnessShortcutStore.kt`, `BuiltInAppDirectory.kt`, `DeepLinkExecutor.kt`.
  - `data/root/` — `RootToolsManager.kt`, `RootToolsModels.kt`, `RootToolsParsers.kt`, `RemoteButtonRemapper.kt`.
  - `data/vpn/` — `EmbeddedTailscaleManager.kt` wrapping `app/libs/tsbridge.aar`.
- **Go embedded Tailscale bridge** (`tsbridge/`):
  - `bridge.go`, `serve.go`, `forward_proxy.go`, `peers_exit.go`, `taildrop.go`, `discovery.go`, `proxy.go`, `build_aar.sh`.

## Build & Test Commands

```bash
# Always use JDK 21 on macOS if default java differs
# JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew testDebugUnitTest --console=plain
./gradlew assembleRelease --console=plain

# Go bridge
cd tsbridge && go test -v ./...
bash tsbridge/build_aar.sh   # Only needed when tsbridge/*.go changes
```

## Mandatory Parity Rules

1. **Settings parity (`SettingsParityTest` — 40/40 settings)**: Whenever you add, rename, or remove a field in `LauncherSettings`, update **all** of:
   - `data/model/Models.kt` (`LauncherSettings`)
   - `data/settings/SettingsSchema.kt` (`SettingKey`, `SettingsPatch`, `toJson`, `parsePatch`, `applyPatch`, `SettingsUiManifest`)
   - `data/settings/SettingsRepository.kt` (DataStore key, read, write, updater)
   - `ui/screens/SettingsOverlay.kt` (+ `MainActivity.kt` callback)
   - `data/web/WebSettingsHtml.kt` (`data-setting-key`, field list, load/save/onchange bindings)
   - `app/src/test/java/com/xtreamtv/launcher/data/settings/SettingsParityTest.kt`
2. **Harness manifest parity (`HarnessPhase3ToolsTest` — 26 tools)**: Keep `AssistantHarness.buildToolsSchema()`, `/api/harness/manifest` in `LocalWebSettingsServer.kt`, and unit tests synchronized.
3. **Web remote parity (`WebRemoteControlTest`)**: Keep remote actions and web UI controls synchronized.
4. **Enum-driven options**: `SettingsSchema`, `SettingsOverlay`, and `WebSettingsHtml` derive dropdown/pill options dynamically from enum entries (e.g., `RemapButtonAction.entries`, `AppTintColor.entries`).

## Lean Fire TV Stick Performance Rules

Target hardware has **1.67 GB RAM** and a 4-core 32-bit ARMv7 CPU:
- Keep `@Immutable` on Compose state/data models and memoize derived lists in `LauncherUiState` using `by lazy(LazyThreadSafetyMode.NONE)`.
- Narrow `_uiState` collectors with `.map { ... }.distinctUntilChanged()`.
- Keep Coil bounded (`allowRgb565(true)`, `10%` memory cache, `32 MB` disk cache, explicit `.size(...)` on every `ImageRequest`).
- Keep Go `tsbridge` memory budget intact (`debug.SetGCPercent(50)`, `debug.SetMemoryLimit(24 << 20)`, `debug.FreeOSMemory()` on `StateRunning`, `Stop()`, and `DiscoverServicesJson()`).
- Pause live AI CC via `CaptionEnginePool.setPausedForAssistantSpeech(true/false)` during assistant STT/TTS, and release native AI runtimes (`CaptionEnginePool.releaseAll()`, `localTts.releaseRuntime()`, `LocalSttTranscriber.releaseWarm()`) on background, external app launch, and `onCleared()`.
- Keep fullscreen playback loops throttled (`1000 ms` on Live TV; `200 ms` only on seekable streams with AI CC active) and avoid unnecessary background polling.
- Keep `AssistantHarness` system prompt prefix static (no `epochMs` at the top) to preserve upstream KV prompt caching, and keep unambiguous commands on `LocalVoiceIntentRouter`.

## Device, Root & Security Rules

- When testing over ADB on a physical Fire TV device, use an isolated ADB server port (e.g., `adb -P 5038`), kill that server afterward (`adb -P 5038 kill-server`), and **never** run `pm clear`.
- Never commit, print, or log API keys, Xtream credentials, or Wi-Fi passphrases.
- Never run live MAC spoofing, device reboots, or HDMI-CEC sleep commands in automated tests.
- Keep Amazon bloat disabling reversible (`pm disable-user --user 0`). Never add `com.amazon.firebat` (Prime Video), `com.amazon.tv.ime`, Wi-Fi, Bluetooth, WebView, or HDMI-CEC services to `PERMANENT_DISABLE_SAFE_BLOAT`.
- Keep `app/build/outputs` and `local.properties` untracked.

## Git & Release Workflow

- Create a lightweight `pre-<feature>` revert tag before starting large changes.
- Verify `testDebugUnitTest` (and `go test ./...` if `tsbridge/` changed) passes before pushing.
- Pushing to `main` triggers `.github/workflows/release.yml`, which tests, builds R8 APKs (`armeabi-v7a`, `arm64-v8a`, `universal`), generates `SHA256SUMS.txt`, and publishes a GitHub Release tagged `v1.0.<run_number>`.
