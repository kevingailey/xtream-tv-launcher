package com.xtreamtv.launcher.data.web

object WebSettingsHtml {

    fun render(schemaJson: String, initialStateJson: String): String {
        val safeSchema = schemaJson.replace("</", "<\\/")
        val safeState = initialStateJson.replace("</", "<\\/")
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Xtream TV Launcher — Settings</title>
<style>
  :root {
    --bg: #0B0C0F;
    --surface: #14171D;
    --surface-2: #1C2028;
    --border: rgba(255,255,255,0.10);
    --text: #F4F6FA;
    --muted: #9BA3B4;
    --accent: #E8389B;
    --on-accent: #FFFFFF;
    --glow: #2E0F24;
    --ok: #22C55E;
    --err: #EF4444;
    --radius: 14px;
  }
  * { box-sizing: border-box; }
  html, body {
    margin: 0;
    padding: 0;
    background: radial-gradient(circle at 12% -10%, var(--glow) 0%, var(--bg) 48%) fixed;
    color: var(--text);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
    line-height: 1.45;
  }
  .wrap {
    max-width: 780px;
    margin: 0 auto;
    padding: 24px 16px 110px;
  }
  header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin-bottom: 20px;
    flex-wrap: wrap;
  }
  .brand {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .logo {
    width: 38px;
    height: 38px;
    border-radius: 10px;
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 900;
    font-size: 20px;
    display: flex;
    align-items: center;
    justify-content: center;
    box-shadow: 0 6px 24px rgba(0,0,0,0.45);
  }
  h1 {
    font-size: 20px;
    margin: 0;
    letter-spacing: -0.02em;
  }
  .sub {
    color: var(--muted);
    font-size: 13px;
    margin: 2px 0 0;
  }
  .badge {
    font-size: 12px;
    font-weight: 600;
    padding: 5px 10px;
    border-radius: 999px;
    background: var(--surface-2);
    border: 1px solid var(--border);
    color: var(--muted);
    display: inline-flex;
    align-items: center;
    gap: 6px;
  }
  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: var(--muted);
  }
  .dot.on { background: var(--accent); box-shadow: 0 0 8px var(--accent); }
  .dot.err { background: var(--err); }
  .card {
    background: rgba(20,23,29,0.92);
    border: 1px solid var(--border);
    border-radius: var(--radius);
    padding: 18px;
    margin-bottom: 14px;
    backdrop-filter: blur(8px);
  }
  .card h2 {
    font-size: 15px;
    margin: 0 0 4px;
  }
  .card .hint {
    font-size: 12px;
    color: var(--muted);
    margin: 0 0 14px;
  }
  .field { margin-bottom: 12px; }
  .field:last-child { margin-bottom: 0; }
  label.lbl {
    display: block;
    font-size: 12px;
    color: var(--muted);
    margin-bottom: 5px;
    font-weight: 500;
  }
  .row2 {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 10px;
  }
  @media (max-width: 560px) {
    .row2 { grid-template-columns: 1fr; }
  }
  input[type="text"], input[type="password"], input[type="url"] {
    width: 100%;
    background: var(--bg);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 10px 12px;
    font-size: 14px;
    outline: none;
    transition: border-color 0.15s;
  }
  input:focus { border-color: var(--accent); }
  .input-group {
    display: flex;
    gap: 6px;
    align-items: center;
  }
  .btn-row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 10px;
  }
  button, a.btn {
    appearance: none;
    border: 1px solid var(--border);
    background: var(--surface-2);
    color: var(--text);
    font-size: 13px;
    font-weight: 600;
    padding: 9px 14px;
    border-radius: 10px;
    cursor: pointer;
    text-decoration: none;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    transition: transform 0.08s, border-color 0.15s, background 0.15s;
  }
  button:hover, a.btn:hover { border-color: rgba(255,255,255,0.28); }
  button:active { transform: scale(0.98); }
  button.primary, a.btn.primary {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
  }
  button.danger {
    color: #FCA5A5;
    border-color: rgba(239,68,68,0.35);
  }
  button.small { padding: 6px 10px; font-size: 12px; border-radius: 8px; }
  button:disabled { opacity: 0.5; cursor: not-allowed; }
  .pills {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
  .pill {
    border-radius: 999px;
    padding: 8px 14px;
    font-size: 13px;
    font-weight: 500;
    background: var(--surface-2);
    border: 1px solid var(--border);
    color: var(--muted);
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    gap: 8px;
  }
  .pill.active {
    background: color-mix(in srgb, var(--accent) 22%, transparent);
    border-color: var(--accent);
    color: var(--text);
    font-weight: 700;
  }
  .swatch {
    width: 14px;
    height: 14px;
    border-radius: 50%;
    border: 1px solid rgba(255,255,255,0.4);
    flex-shrink: 0;
  }
  .toggle-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 8px 0;
  }
  .switch {
    position: relative;
    display: inline-block;
    width: 46px;
    height: 26px;
    flex-shrink: 0;
  }
  .switch input { opacity: 0; width: 0; height: 0; }
  .slider {
    position: absolute;
    inset: 0;
    background: var(--surface-2);
    border: 1px solid var(--border);
    border-radius: 999px;
    cursor: pointer;
    transition: 0.18s;
  }
  .slider:before {
    content: "";
    position: absolute;
    height: 18px;
    width: 18px;
    left: 3px;
    top: 3px;
    background: #fff;
    border-radius: 50%;
    transition: 0.18s;
  }
  .switch input:checked + .slider {
    background: var(--accent);
    border-color: var(--accent);
  }
  .switch input:checked + .slider:before { transform: translateX(20px); }
  .list-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 9px 12px;
    background: var(--bg);
    border: 1px solid var(--border);
    border-radius: 10px;
    margin-bottom: 7px;
  }
  .list-item.hidden { opacity: 0.58; }
  .list-title { font-size: 13px; font-weight: 600; }
  .list-meta { font-size: 11px; color: var(--muted); }
  .chips { display: flex; flex-wrap: wrap; gap: 7px; margin-bottom: 10px; }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 5px 10px;
    border-radius: 999px;
    background: var(--surface-2);
    border: 1px solid var(--border);
    font-size: 12px;
  }
  .chip button {
    border: none;
    background: transparent;
    color: var(--muted);
    padding: 0 2px;
    font-size: 14px;
    line-height: 1;
  }
  .msg {
    margin-top: 10px;
    font-size: 13px;
    padding: 8px 12px;
    border-radius: 9px;
    background: var(--surface-2);
    border: 1px solid var(--border);
  }
  .msg.ok { border-color: rgba(34,197,94,0.45); color: #86EFAC; }
  .msg.err { border-color: rgba(239,68,68,0.45); color: #FCA5A5; }
  .save-bar {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    background: rgba(11,12,15,0.94);
    border-top: 1px solid var(--border);
    padding: 12px 16px;
    backdrop-filter: blur(12px);
  }
  .save-bar-inner {
    max-width: 780px;
    margin: 0 auto;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
  }
  .toast {
    font-size: 13px;
    color: var(--muted);
  }
  .toast.ok { color: #86EFAC; }
  .toast.err { color: #FCA5A5; }
  .tabs {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 6px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 5px;
    margin-bottom: 18px;
  }
  .tab-btn {
    border: none;
    background: transparent;
    color: var(--muted);
    font-size: 14px;
    font-weight: 700;
    padding: 10px 14px;
    border-radius: 9px;
    justify-content: center;
  }
  .tab-btn.active {
    background: var(--accent);
    color: var(--on-accent);
  }
  .np-card {
    background: linear-gradient(125deg, color-mix(in srgb, var(--glow) 90%, transparent), var(--surface));
    border: 1px solid color-mix(in srgb, var(--accent) 40%, var(--border));
  }
  .np-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
  }
  .np-eyebrow {
    font-size: 10px;
    font-weight: 800;
    letter-spacing: 0.1em;
    text-transform: uppercase;
    color: var(--accent);
  }
  .np-title {
    font-size: 17px;
    font-weight: 800;
    margin-top: 2px;
  }
  .np-sub {
    font-size: 12px;
    color: var(--muted);
    margin-top: 2px;
  }
  .quick-grid {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 8px;
  }
  @media (max-width: 480px) {
    .quick-grid { grid-template-columns: repeat(2, 1fr); }
  }
  .quick-grid button {
    justify-content: center;
    padding: 10px 8px;
    font-size: 12px;
  }
  .dpad-wrap {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    padding: 6px 0;
  }
  .dpad {
    display: grid;
    grid-template-columns: 74px 74px 74px;
    grid-template-rows: 74px 74px 74px;
    gap: 10px;
    justify-content: center;
    align-items: center;
  }
  .dpad-btn {
    width: 74px;
    height: 74px;
    border-radius: 50%;
    justify-content: center;
    font-size: 22px;
    padding: 0;
    user-select: none;
    touch-action: manipulation;
    background: var(--surface-2);
    border: 1px solid rgba(255,255,255,0.14);
  }
  .dpad-ok {
    background: var(--accent);
    color: var(--on-accent);
    border-color: var(--accent);
    font-size: 16px;
    font-weight: 900;
    box-shadow: 0 0 24px color-mix(in srgb, var(--accent) 45%, transparent);
  }
  .dpad-side {
    display: flex;
    gap: 14px;
    width: 100%;
    max-width: 270px;
    justify-content: space-between;
  }
  .dpad-side button {
    flex: 1;
    justify-content: center;
    padding: 11px 12px;
    touch-action: manipulation;
  }
  .ctrl-grid {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 8px;
    margin-bottom: 10px;
  }
  .ctrl-grid.vol {
    grid-template-columns: repeat(5, 1fr);
    margin-bottom: 0;
  }
  @media (max-width: 520px) {
    .ctrl-grid { grid-template-columns: repeat(2, 1fr); }
    .ctrl-grid.vol { grid-template-columns: repeat(3, 1fr); }
  }
  .ctrl-grid button {
    justify-content: center;
    padding: 12px 8px;
    font-size: 12px;
    touch-action: manipulation;
  }
  .kb-hint {
    font-size: 11px;
    color: var(--muted);
    margin-top: 8px;
    text-align: center;
  }
  .remote-toast {
    text-align: center;
    font-size: 12px;
    color: var(--muted);
    min-height: 18px;
    margin-top: 8px;
  }
  .remote-toast.ok { color: #86EFAC; }
  .remote-toast.err { color: #FCA5A5; }
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="brand">
      <div class="logo">X</div>
      <div>
        <h1>Xtream TV</h1>
        <p class="sub">Web remote &amp; settings synced live with your TV</p>
      </div>
    </div>
    <div class="badge" id="connBadge"><span class="dot" id="connDot"></span><span id="connText">Connecting…</span></div>
  </header>

  <nav class="tabs" role="tablist">
    <button type="button" class="tab-btn active" id="tabBtnSettings" role="tab">⚙ Settings</button>
    <button type="button" class="tab-btn" id="tabBtnRemote" role="tab">🎮 Remote</button>
  </nav>

  <div id="panel-remote" style="display:none">
    <section class="card np-card">
      <div class="np-row">
        <div>
          <div class="np-eyebrow" id="npScreen">HOME</div>
          <div class="np-title" id="npTitle">Ready</div>
          <div class="np-sub" id="npSub">Tap any button below to control your TV</div>
        </div>
        <button type="button" class="danger small" id="btnRemoteStop" data-remote-action="stop" style="display:none">■ Stop</button>
      </div>
    </section>

    <section class="card">
      <div class="dpad-wrap">
        <div class="dpad">
          <div></div>
          <button type="button" class="dpad-btn" data-remote-action="up" aria-label="Up">▲</button>
          <div></div>
          <button type="button" class="dpad-btn" data-remote-action="left" aria-label="Left">◀</button>
          <button type="button" class="dpad-btn dpad-ok" data-remote-action="select" aria-label="OK">OK</button>
          <button type="button" class="dpad-btn" data-remote-action="right" aria-label="Right">▶</button>
          <div></div>
          <button type="button" class="dpad-btn" data-remote-action="down" aria-label="Down">▼</button>
          <div></div>
        </div>
        <div class="dpad-side">
          <button type="button" data-remote-action="back">← Back</button>
          <button type="button" data-remote-action="home">⌂ Home</button>
        </div>
      </div>
      <div class="remote-toast" id="remoteToast"></div>
    </section>

    <section class="card">
      <h2>Playback, Channels &amp; Volume</h2>
      <p class="hint">Control live TV zapping, catch-up restart, seek, and TV volume.</p>
      <div class="ctrl-grid">
        <button type="button" data-remote-action="rewind">⏪ −15s</button>
        <button type="button" class="primary" data-remote-action="play_pause">⏯ Play/Pause</button>
        <button type="button" data-remote-action="fast_forward">⏩ +30s</button>
        <button type="button" data-remote-action="restart_show">↺ Restart</button>
      </div>
      <div class="ctrl-grid vol">
        <button type="button" data-remote-action="channel_down">CH −</button>
        <button type="button" data-remote-action="channel_up">CH +</button>
        <button type="button" data-remote-action="volume_mute">🔇 Mute</button>
        <button type="button" data-remote-action="volume_down">🔉 Vol −</button>
        <button type="button" data-remote-action="volume_up">🔊 Vol +</button>
      </div>
    </section>

    <section class="card">
      <h2>Quick Jump</h2>
      <div class="quick-grid">
        <button type="button" data-remote-action="home">Home</button>
        <button type="button" data-remote-action="live_tv">Live Guide</button>
        <button type="button" data-remote-action="movies">Movies</button>
        <button type="button" data-remote-action="series">TV Shows</button>
        <button type="button" data-remote-action="search">Search</button>
        <button type="button" data-remote-action="apps">Apps</button>
        <button type="button" data-remote-action="settings">Settings</button>
        <button type="button" data-remote-action="tailscale">Tailscale</button>
      </div>
    </section>

    <section class="card">
      <h2>Remote Keyboard &amp; Search</h2>
      <p class="hint">Type a query to jump straight to Search on TV, or send keystrokes into the focused text box.</p>
      <div class="input-group">
        <input type="text" id="remoteTextInput" placeholder="Search shows, channels, movies…">
      </div>
      <div class="btn-row">
        <button type="button" class="primary small" id="btnRemoteSearch" data-remote-action="search_text">Search on TV</button>
        <button type="button" class="small" id="btnRemoteType" data-remote-action="type_text">Type into Box</button>
      </div>
      <p class="kb-hint">Desktop keys: Arrows = D-pad · Enter = OK · Esc/Backspace = Back · Space = Play/Pause · +/− = Volume</p>
    </section>
  </div>

  <div id="panel-settings">

  <section class="card" id="card-account">
    <h2>Xtream Codes Account</h2>
    <p class="hint">Server URL, username, and password for live TV, catch-up, movies, and series.</p>
    <div class="field">
      <label class="lbl" for="f-serverUrl">Server URL</label>
      <input id="f-serverUrl" data-setting-key="serverUrl" type="url" placeholder="http://provider.com:8080" autocomplete="off">
    </div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-username">Username</label>
        <input id="f-username" data-setting-key="username" type="text" autocomplete="off">
      </div>
      <div class="field">
        <label class="lbl" for="f-password">Password</label>
        <div class="input-group">
          <input id="f-password" data-setting-key="password" type="password" autocomplete="off">
          <button type="button" class="small" id="btnTogglePw">Show</button>
        </div>
      </div>
    </div>
    <div class="btn-row">
      <button type="button" class="primary" id="btnSaveCreds">Save &amp; Connect</button>
      <button type="button" id="btnTestConn">Test Login</button>
      <button type="button" id="btnRefreshCatalog">Refresh Catalog</button>
    </div>
    <div id="connResult"></div>
  </section>

  <section class="card" id="card-appearance">
    <h2>Appearance &amp; Tint Color</h2>
    <p class="hint">Changes focus rings, badges, progress bars, and highlights across the TV UI and this page.</p>
    <div class="pills" id="f-tintColor" data-setting-key="tintColor"></div>
  </section>

  <section class="card" id="card-playback">
    <h2>Playback &amp; Catch-Up</h2>
    <p class="hint">Live stream format, catch-up replay format, and home hero preview behavior.</p>
    <div class="field">
      <label class="lbl">Live TV Stream Format</label>
      <div class="pills" id="f-streamFormat" data-setting-key="streamFormat"></div>
    </div>
    <div class="field">
      <label class="lbl">Catch-Up / Restart Format</label>
      <div class="pills" id="f-catchUpFormat" data-setting-key="catchUpFormat"></div>
    </div>
    <div class="field">
      <label class="lbl">Hero Preview Dwell Delay</label>
      <div class="pills" id="f-previewDwellMs" data-setting-key="previewDwellMs"></div>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Mute Hero Preview</div>
        <div class="list-meta">Play live hero preview muted until you select a channel</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-mutePreview" data-setting-key="mutePreview">
        <span class="slider"></span>
      </label>
    </div>
  </section>

  <section class="card" id="card-rows">
    <h2>Home Rows</h2>
    <p class="hint">Reorder or hide rows shown on the TV home screen.</p>
    <div id="f-rowOrder" data-setting-key="rowOrder"></div>
    <div id="f-hiddenRowIds" data-setting-key="hiddenRowIds" style="display:none"></div>
    <div class="btn-row">
      <button type="button" class="small" id="btnResetRows">Reset Row Customization</button>
    </div>
  </section>

  <section class="card" id="card-favorites">
    <h2>Favorite Channels</h2>
    <p class="hint">Manage pinned live TV channel stream IDs.</p>
    <div class="chips" id="f-favoriteChannelIds" data-setting-key="favoriteChannelIds"></div>
    <div class="input-group">
      <input type="text" id="favAddInput" placeholder="Add stream ID (e.g. 1042)">
      <button type="button" class="small" id="btnAddFav">Add</button>
      <button type="button" class="small danger" id="btnClearFavs">Clear All</button>
    </div>
  </section>

  <section class="card" id="card-tailscale">
    <h2>Built-in Tailscale &amp; Demo Mode</h2>
    <p class="hint">Remote access without installing a separate VPN app.</p>
    <div id="tsStatusBox" class="list-item" style="margin-bottom:10px"></div>
    <div class="btn-row" id="tsActions" style="margin-top:0;margin-bottom:10px">
      <button type="button" class="primary small" id="btnTsConnect">Connect</button>
      <button type="button" class="small" id="btnTsDisconnect">Disconnect</button>
      <button type="button" class="small danger" id="btnTsLogout">Sign Out</button>
      <a class="btn small primary" id="btnTsAuthLink" href="#" target="_blank" rel="noopener" style="display:none">Open Tailscale Sign-In</a>
    </div>
    <div class="input-group" style="margin-bottom:12px">
      <input type="text" id="tsAuthKeyInput" placeholder="Pre-auth key (tskey-auth-...)">
      <button type="button" class="small" id="btnTsAuthKey">Sign In</button>
    </div>
    <div class="toggle-row" style="border-top:1px solid var(--border);padding-top:12px">
      <div>
        <div class="list-title">Demo Mode</div>
        <div class="list-meta">Browse sample channels, movies, and series without a server</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-demoMode" data-setting-key="demoMode">
        <span class="slider"></span>
      </label>
    </div>
  </section>

  <section class="card" id="card-extra" style="display:none">
    <h2>Additional Settings</h2>
    <p class="hint">Auto-generated controls for newly added schema fields.</p>
    <div id="extraFields"></div>
  </section>
  </div>
</div>

<div class="save-bar" id="saveBar">
  <div class="save-bar-inner">
    <span class="toast" id="toast">All changes synced</span>
    <button type="button" class="primary" id="btnSaveAll">Save All Changes</button>
  </div>
</div>

<script>
window.__SETTINGS_SCHEMA__ = $safeSchema;
window.__INITIAL_STATE__ = $safeState;
</script>
<script>
(function() {
  const schema = window.__SETTINGS_SCHEMA__ || [];
  let appState = window.__INITIAL_STATE__ || { settings: {}, rows: [], tailscale: {}, connection: {}, favoriteChannelNames: {} };
  let draft = deepClone(appState.settings || {});
  const HANDLED_KEYS = new Set([
    "serverUrl", "username", "password", "tintColor", "streamFormat",
    "catchUpFormat", "previewDwellMs", "mutePreview", "rowOrder",
    "hiddenRowIds", "favoriteChannelIds", "demoMode"
  ]);

  const TINT_GLOW = {
    MAGENTA: ["#E8389B", "#2E0F24", "#FFFFFF"],
    EMERALD: ["#1CE783", "#102A22", "#0B0C0F"],
    ELECTRIC_BLUE: ["#38BDF8", "#0F2233", "#0B0C0F"],
    VIOLET: ["#A855F7", "#211233", "#FFFFFF"],
    CORAL: ["#FF5C5C", "#331416", "#FFFFFF"],
    AMBER: ["#F59E0B", "#2E200B", "#0B0C0F"],
    WHITE: ["#F8FAFC", "#1B202B", "#0B0C0F"]
  };

  function deepClone(obj) { return JSON.parse(JSON.stringify(obj)); }
  function descriptorFor(key) { return schema.find(d => d.key === key) || { key, options: [] }; }

  function setToast(text, kind) {
    const el = document.getElementById("toast");
    el.textContent = text;
    el.className = "toast" + (kind ? " " + kind : "");
  }

  function applyTheme(tintName) {
    const desc = descriptorFor("tintColor");
    const opt = (desc.options || []).find(o => o.value === tintName);
    const pair = TINT_GLOW[tintName];
    const accent = pair ? pair[0] : (opt && opt.colorHex) || "#E8389B";
    const glow = pair ? pair[1] : "#2E0F24";
    const onAccent = pair ? pair[2] : "#FFFFFF";
    document.documentElement.style.setProperty("--accent", accent);
    document.documentElement.style.setProperty("--glow", glow);
    document.documentElement.style.setProperty("--on-accent", onAccent);
  }

  function renderConnectionBadge() {
    const conn = appState.connection || {};
    const label = conn.label || "Ready";
    const dot = document.getElementById("connDot");
    const txt = document.getElementById("connText");
    txt.textContent = label;
    dot.className = "dot" + (label.toLowerCase().includes("error") ? " err" : (label.toLowerCase().includes("connected") || label.toLowerCase().includes("demo") ? " on" : ""));
  }

  function renderPills(containerId, key, parseVal) {
    const box = document.getElementById(containerId);
    box.innerHTML = "";
    const desc = descriptorFor(key);
    (desc.options || []).forEach(opt => {
      const btn = document.createElement("button");
      btn.type = "button";
      const targetVal = parseVal ? parseVal(opt.value) : opt.value;
      btn.className = "pill" + (draft[key] === targetVal ? " active" : "");
      if (opt.colorHex) {
        const sw = document.createElement("span");
        sw.className = "swatch";
        sw.style.background = opt.colorHex;
        btn.appendChild(sw);
      }
      const sp = document.createElement("span");
      sp.textContent = opt.label;
      btn.appendChild(sp);
      btn.addEventListener("click", () => {
        draft[key] = targetVal;
        if (key === "tintColor") applyTheme(targetVal);
        renderAll();
        patchSettings({ [key]: targetVal });
      });
      box.appendChild(btn);
    });
  }

  function getOrderedRowIds() {
    const apiRows = (appState.rows || []).map(r => r.id);
    const saved = Array.isArray(draft.rowOrder) ? draft.rowOrder : [];
    const seen = new Set();
    const out = [];
    saved.forEach(id => { if (!seen.has(id)) { seen.add(id); out.push(id); } });
    apiRows.forEach(id => { if (!seen.has(id)) { seen.add(id); out.push(id); } });
    return out;
  }

  function renderRows() {
    const box = document.getElementById("f-rowOrder");
    box.innerHTML = "";
    const rowMap = {};
    (appState.rows || []).forEach(r => { rowMap[r.id] = r; });
    const hiddenSet = new Set(Array.isArray(draft.hiddenRowIds) ? draft.hiddenRowIds : []);
    const orderedIds = getOrderedRowIds();

    if (orderedIds.length === 0) {
      const empty = document.createElement("div");
      empty.className = "list-meta";
      empty.textContent = "Rows will appear here once channels load on the TV.";
      box.appendChild(empty);
      return;
    }

    orderedIds.forEach((id, idx) => {
      const info = rowMap[id];
      const isHidden = hiddenSet.has(id);
      const item = document.createElement("div");
      item.className = "list-item" + (isHidden ? " hidden" : "");

      const left = document.createElement("div");
      const title = document.createElement("div");
      title.className = "list-title";
      title.textContent = info ? info.title : id;
      const meta = document.createElement("div");
      meta.className = "list-meta";
      meta.textContent = (info ? info.itemCount + " items" : "Saved row ID") + (isHidden ? " · Hidden" : "");
      left.appendChild(title);
      left.appendChild(meta);

      const ctrls = document.createElement("div");
      ctrls.style.display = "flex";
      ctrls.style.gap = "6px";

      const up = document.createElement("button");
      up.type = "button";
      up.className = "small";
      up.textContent = "▲";
      up.disabled = idx === 0;
      up.onclick = () => moveRow(idx, -1);

      const dn = document.createElement("button");
      dn.type = "button";
      dn.className = "small";
      dn.textContent = "▼";
      dn.disabled = idx === orderedIds.length - 1;
      dn.onclick = () => moveRow(idx, 1);

      const tog = document.createElement("button");
      tog.type = "button";
      tog.className = "small";
      tog.textContent = isHidden ? "Show" : "Hide";
      tog.onclick = () => toggleRowHidden(id);

      ctrls.appendChild(up);
      ctrls.appendChild(dn);
      ctrls.appendChild(tog);
      item.appendChild(left);
      item.appendChild(ctrls);
      box.appendChild(item);
    });
  }

  function moveRow(idx, delta) {
    const ids = getOrderedRowIds();
    const target = idx + delta;
    if (target < 0 || target >= ids.length) return;
    const tmp = ids[idx];
    ids[idx] = ids[target];
    ids[target] = tmp;
    draft.rowOrder = ids;
    renderRows();
    patchSettings({ rowOrder: ids });
  }

  function toggleRowHidden(id) {
    const set = new Set(Array.isArray(draft.hiddenRowIds) ? draft.hiddenRowIds : []);
    if (set.has(id)) set.delete(id); else set.add(id);
    draft.hiddenRowIds = Array.from(set);
    renderRows();
    patchSettings({ hiddenRowIds: draft.hiddenRowIds });
  }

  function renderFavorites() {
    const box = document.getElementById("f-favoriteChannelIds");
    box.innerHTML = "";
    const favs = Array.isArray(draft.favoriteChannelIds) ? draft.favoriteChannelIds : [];
    const names = appState.favoriteChannelNames || {};
    if (favs.length === 0) {
      const m = document.createElement("span");
      m.className = "list-meta";
      m.textContent = "No favorite channels pinned yet.";
      box.appendChild(m);
      return;
    }
    favs.forEach(id => {
      const chip = document.createElement("span");
      chip.className = "chip";
      const label = document.createElement("span");
      label.textContent = names[id] ? names[id] + " (#" + id + ")" : "#" + id;
      const rm = document.createElement("button");
      rm.type = "button";
      rm.textContent = "×";
      rm.title = "Remove " + id;
      rm.onclick = () => {
        draft.favoriteChannelIds = favs.filter(x => x !== id);
        renderFavorites();
        patchSettings({ favoriteChannelIds: draft.favoriteChannelIds });
      };
      chip.appendChild(label);
      chip.appendChild(rm);
      box.appendChild(chip);
    });
  }

  function renderTailscale() {
    const ts = appState.tailscale || {};
    const box = document.getElementById("tsStatusBox");
    box.innerHTML = "";
    const left = document.createElement("div");
    const t = document.createElement("div");
    t.className = "list-title";
    t.textContent = "Status: " + (ts.statusLabel || ts.status || "Unknown");
    const m = document.createElement("div");
    m.className = "list-meta";
    const parts = [];
    if (ts.selfIp) parts.push("IP " + ts.selfIp);
    if (ts.tailnetName) parts.push(ts.tailnetName);
    if (ts.errorMessage) parts.push(ts.errorMessage);
    m.textContent = parts.join(" · ") || "Not connected to a tailnet";
    left.appendChild(t);
    left.appendChild(m);
    const dot = document.createElement("span");
    dot.className = "dot" + (ts.isConnected ? " on" : (ts.status === "ERROR" ? " err" : ""));
    box.appendChild(left);
    box.appendChild(dot);

    const authLink = document.getElementById("btnTsAuthLink");
    if (ts.authUrl) {
      authLink.href = ts.authUrl;
      authLink.style.display = "inline-flex";
    } else {
      authLink.style.display = "none";
    }
  }

  function renderExtraSchemaFields() {
    const extras = schema.filter(d => !HANDLED_KEYS.has(d.key));
    const card = document.getElementById("card-extra");
    const container = document.getElementById("extraFields");
    if (extras.length === 0) {
      card.style.display = "none";
      return;
    }
    card.style.display = "block";
    container.innerHTML = "";
    extras.forEach(d => {
      const wrap = document.createElement("div");
      wrap.className = "field";
      const lbl = document.createElement("label");
      lbl.className = "lbl";
      lbl.textContent = d.label || d.key;
      wrap.appendChild(lbl);
      if (d.inputType === "TOGGLE") {
        const inp = document.createElement("input");
        inp.type = "checkbox";
        inp.checked = Boolean(draft[d.key]);
        inp.dataset.settingKey = d.key;
        inp.onchange = () => { draft[d.key] = inp.checked; patchSettings({ [d.key]: inp.checked }); };
        wrap.appendChild(inp);
      } else {
        const inp = document.createElement("input");
        inp.type = d.inputType === "PASSWORD" ? "password" : "text";
        inp.value = draft[d.key] == null ? "" : (Array.isArray(draft[d.key]) ? draft[d.key].join(", ") : String(draft[d.key]));
        inp.dataset.settingKey = d.key;
        inp.onchange = () => {
          draft[d.key] = (d.inputType === "STRING_LIST" || d.inputType === "STRING_SET")
            ? inp.value.split(",").map(s => s.trim()).filter(Boolean)
            : inp.value;
        };
        wrap.appendChild(inp);
      }
      container.appendChild(wrap);
    });
  }

  function renderAll() {
    applyTheme(draft.tintColor);
    renderConnectionBadge();
    document.getElementById("f-serverUrl").value = draft.serverUrl || "";
    document.getElementById("f-username").value = draft.username || "";
    document.getElementById("f-password").value = draft.password || "";
    document.getElementById("f-mutePreview").checked = Boolean(draft.mutePreview);
    document.getElementById("f-demoMode").checked = Boolean(draft.demoMode);
    renderPills("f-tintColor", "tintColor");
    renderPills("f-streamFormat", "streamFormat");
    renderPills("f-catchUpFormat", "catchUpFormat");
    renderPills("f-previewDwellMs", "previewDwellMs", v => Number(v));
    renderRows();
    renderFavorites();
    renderTailscale();
    renderExtraSchemaFields();
  }

  async function patchSettings(patch) {
    setToast("Saving…");
    try {
      const res = await fetch("/api/settings", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(patch)
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      appState = data;
      draft = deepClone(data.settings || {});
      renderAll();
      setToast("Saved to TV", "ok");
    } catch (err) {
      setToast("Error: " + err.message, "err");
    }
  }

  async function tailscaleAction(action, authKey) {
    setToast("Updating Tailscale…");
    try {
      const res = await fetch("/api/tailscale", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, authKey: authKey || "" })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.tailscale) appState.tailscale = data.tailscale;
      renderTailscale();
      setToast("Tailscale action sent", "ok");
    } catch (err) {
      setToast("Tailscale error: " + err.message, "err");
    }
  }

  document.getElementById("btnTogglePw").onclick = () => {
    const el = document.getElementById("f-password");
    const btn = document.getElementById("btnTogglePw");
    if (el.type === "password") { el.type = "text"; btn.textContent = "Hide"; }
    else { el.type = "password"; btn.textContent = "Show"; }
  };

  document.getElementById("btnSaveCreds").onclick = () => {
    draft.serverUrl = document.getElementById("f-serverUrl").value;
    draft.username = document.getElementById("f-username").value;
    draft.password = document.getElementById("f-password").value;
    patchSettings({
      serverUrl: draft.serverUrl,
      username: draft.username,
      password: draft.password
    });
  };

  document.getElementById("btnTestConn").onclick = async () => {
    const box = document.getElementById("connResult");
    box.innerHTML = '<div class="msg">Testing login…</div>';
    try {
      const res = await fetch("/api/test-connection", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          serverUrl: document.getElementById("f-serverUrl").value,
          username: document.getElementById("f-username").value,
          password: document.getElementById("f-password").value
        })
      });
      const data = await res.json();
      box.innerHTML = "";
      const div = document.createElement("div");
      div.className = "msg " + (data.success ? "ok" : "err");
      div.textContent = data.message || (data.success ? "Connected!" : "Connection failed");
      box.appendChild(div);
    } catch (err) {
      box.innerHTML = "";
      const div = document.createElement("div");
      div.className = "msg err";
      div.textContent = "Request failed: " + err.message;
      box.appendChild(div);
    }
  };

  document.getElementById("btnRefreshCatalog").onclick = async () => {
    setToast("Refreshing catalog…");
    try {
      const res = await fetch("/api/refresh", { method: "POST" });
      if (!res.ok) throw new Error("HTTP " + res.status);
      setToast("Catalog refresh triggered on TV", "ok");
    } catch (err) {
      setToast("Error: " + err.message, "err");
    }
  };

  document.getElementById("f-mutePreview").onchange = (e) => {
    draft.mutePreview = e.target.checked;
    patchSettings({ mutePreview: draft.mutePreview });
  };

  document.getElementById("f-demoMode").onchange = (e) => {
    draft.demoMode = e.target.checked;
    patchSettings({ demoMode: draft.demoMode });
  };

  document.getElementById("btnResetRows").onclick = () => {
    draft.rowOrder = [];
    draft.hiddenRowIds = [];
    renderRows();
    patchSettings({ rowOrder: [], hiddenRowIds: [] });
  };

  document.getElementById("btnAddFav").onclick = () => {
    const inp = document.getElementById("favAddInput");
    const val = inp.value.trim();
    if (!val) return;
    const set = new Set(Array.isArray(draft.favoriteChannelIds) ? draft.favoriteChannelIds : []);
    set.add(val);
    draft.favoriteChannelIds = Array.from(set);
    inp.value = "";
    renderFavorites();
    patchSettings({ favoriteChannelIds: draft.favoriteChannelIds });
  };

  document.getElementById("btnClearFavs").onclick = () => {
    draft.favoriteChannelIds = [];
    renderFavorites();
    patchSettings({ favoriteChannelIds: [] });
  };

  document.getElementById("btnTsConnect").onclick = () => tailscaleAction("connect");
  document.getElementById("btnTsDisconnect").onclick = () => tailscaleAction("disconnect");
  document.getElementById("btnTsLogout").onclick = () => tailscaleAction("logout");
  document.getElementById("btnTsAuthKey").onclick = () => {
    const key = document.getElementById("tsAuthKeyInput").value.trim();
    if (!key) { setToast("Enter a pre-auth key first", "err"); return; }
    tailscaleAction("auth_key", key);
    document.getElementById("tsAuthKeyInput").value = "";
  };

  document.getElementById("btnSaveAll").onclick = () => {
    draft.serverUrl = document.getElementById("f-serverUrl").value;
    draft.username = document.getElementById("f-username").value;
    draft.password = document.getElementById("f-password").value;
    draft.mutePreview = document.getElementById("f-mutePreview").checked;
    draft.demoMode = document.getElementById("f-demoMode").checked;
    patchSettings(draft);
  };

  // --- Web Remote Control ---
  let activeTab = (location.hash === "#remote") ? "remote" : "settings";
  let statusPollTimer = null;

  function setRemoteToast(msg, kind) {
    const el = document.getElementById("remoteToast");
    if (!el) return;
    el.textContent = msg || "";
    el.className = "remote-toast" + (kind ? " " + kind : "");
  }

  function renderNowPlaying(np) {
    if (!np) return;
    const screenEl = document.getElementById("npScreen");
    const titleEl = document.getElementById("npTitle");
    const subEl = document.getElementById("npSub");
    const stopBtn = document.getElementById("btnRemoteStop");
    if (screenEl) screenEl.textContent = (np.screen || "Home").toUpperCase() + (np.isPlaying ? " · PLAYING" : "");
    if (titleEl) titleEl.textContent = np.title || np.screen || "Ready";
    if (subEl) subEl.textContent = np.subtitle || (np.isPlaying ? "Use playback & channel buttons below" : "Tap any button below to control your TV");
    if (stopBtn) stopBtn.style.display = np.isPlaying ? "inline-flex" : "none";
  }

  async function pollRemoteStatus() {
    if (activeTab !== "remote") return;
    try {
      const res = await fetch("/api/remote/status");
      if (!res.ok) return;
      const data = await res.json();
      if (data.nowPlaying) renderNowPlaying(data.nowPlaying);
    } catch (_) {}
  }

  function switchTab(tab) {
    activeTab = tab === "remote" ? "remote" : "settings";
    const isRemote = activeTab === "remote";
    document.getElementById("panel-settings").style.display = isRemote ? "none" : "block";
    document.getElementById("panel-remote").style.display = isRemote ? "block" : "none";
    document.getElementById("saveBar").style.display = isRemote ? "none" : "block";
    document.getElementById("tabBtnSettings").className = "tab-btn" + (isRemote ? "" : " active");
    document.getElementById("tabBtnRemote").className = "tab-btn" + (isRemote ? " active" : "");
    if (location.hash !== "#" + activeTab) history.replaceState(null, "", "#" + activeTab);
    if (statusPollTimer) { clearInterval(statusPollTimer); statusPollTimer = null; }
    if (isRemote) {
      pollRemoteStatus();
      statusPollTimer = setInterval(pollRemoteStatus, 2500);
    }
  }

  async function sendRemote(action, text) {
    if (navigator.vibrate) { try { navigator.vibrate(12); } catch (_) {} }
    try {
      const payload = text != null ? { action, text } : { action };
      const res = await fetch("/api/remote", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.nowPlaying) renderNowPlaying(data.nowPlaying);
      setRemoteToast("Sent: " + action.replace(/_/g, " "), "ok");
    } catch (err) {
      setRemoteToast("Error: " + err.message, "err");
    }
  }

  document.getElementById("tabBtnSettings").onclick = () => switchTab("settings");
  document.getElementById("tabBtnRemote").onclick = () => switchTab("remote");

  document.querySelectorAll("[data-remote-action]").forEach(btn => {
    const act = btn.getAttribute("data-remote-action");
    if (act === "search_text" || act === "type_text") return;
    btn.addEventListener("click", () => sendRemote(act));
  });

  document.getElementById("btnRemoteSearch").onclick = () => {
    const inp = document.getElementById("remoteTextInput");
    sendRemote("search_text", inp.value.trim());
  };

  document.getElementById("btnRemoteType").onclick = () => {
    const inp = document.getElementById("remoteTextInput");
    const val = inp.value;
    if (!val) { setRemoteToast("Enter text first", "err"); return; }
    sendRemote("type_text", val);
    inp.value = "";
  };

  document.getElementById("remoteTextInput").addEventListener("keydown", e => {
    if (e.key === "Enter") {
      e.preventDefault();
      sendRemote("search_text", e.target.value.trim());
    }
  });

  document.addEventListener("keydown", e => {
    if (activeTab !== "remote") return;
    const tag = (document.activeElement && document.activeElement.tagName || "").toLowerCase();
    if (tag === "input" || tag === "textarea") return;
    const keyMap = {
      ArrowUp: "up",
      ArrowDown: "down",
      ArrowLeft: "left",
      ArrowRight: "right",
      Enter: "select",
      Backspace: "back",
      Escape: "back",
      " ": "play_pause",
      "+": "volume_up",
      "=": "volume_up",
      "-": "volume_down"
    };
    const mapped = keyMap[e.key];
    if (mapped) {
      e.preventDefault();
      sendRemote(mapped);
    }
  });

  renderAll();
  renderNowPlaying(appState.nowPlaying);
  switchTab(activeTab);
})();
</script>
</body>
</html>
"""
    }
}
