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
    grid-template-columns: repeat(4, 1fr);
    gap: 5px;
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
    font-size: 13px;
    font-weight: 700;
    padding: 9px 6px;
    border-radius: 9px;
    justify-content: center;
    white-space: nowrap;
  }
  .tab-btn.active {
    background: var(--accent);
    color: var(--on-accent);
  }
  .diag-pill {
    font-size: 10px;
    font-weight: 800;
    padding: 3px 8px;
    border-radius: 999px;
    letter-spacing: 0.04em;
    flex-shrink: 0;
  }
  .diag-pill.OK { background: rgba(34,197,94,0.18); color: #86EFAC; border: 1px solid rgba(34,197,94,0.45); }
  .diag-pill.WARN { background: rgba(251,191,36,0.18); color: #FDE68A; border: 1px solid rgba(251,191,36,0.45); }
  .diag-pill.FAIL { background: rgba(239,68,68,0.18); color: #FCA5A5; border: 1px solid rgba(239,68,68,0.45); }
  .portal-banner {
    background: rgba(251,191,36,0.12);
    border: 1px solid rgba(251,191,36,0.5);
    border-radius: 11px;
    padding: 12px;
    margin-bottom: 12px;
  }
  .ch-list {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin-top: 12px;
  }
  .ch-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 10px 12px;
    background: var(--bg);
    border: 1px solid var(--border);
    border-radius: 10px;
  }
  .ch-num {
    font-size: 11px;
    font-weight: 800;
    color: var(--accent);
    min-width: 34px;
  }
  .ch-main { flex: 1; min-width: 0; }
  .ch-name { font-size: 13px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .ch-meta { font-size: 11px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .ch-actions { display: flex; gap: 6px; flex-shrink: 0; }
  select.sel {
    background: var(--bg);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 9px 10px;
    font-size: 13px;
  }
  .file-btn {
    position: relative;
    overflow: hidden;
    display: inline-flex;
    align-items: center;
  }
  .file-btn input[type="file"] {
    position: absolute;
    inset: 0;
    opacity: 0;
    cursor: pointer;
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
  .chat-head {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 10px;
    margin-bottom: 10px;
  }
  .chat-model-bar {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
    margin-bottom: 10px;
  }
  .chat-box {
    display: flex;
    flex-direction: column;
    gap: 10px;
    min-height: 280px;
    max-height: 440px;
    overflow-y: auto;
    padding: 12px;
    border-radius: 12px;
    background: rgba(0, 0, 0, 0.28);
    border: 1px solid var(--border);
    margin-bottom: 10px;
  }
  .mini-chat-box {
    display: flex;
    flex-direction: column;
    gap: 8px;
    min-height: 92px;
    max-height: 175px;
    overflow-y: auto;
    padding: 10px;
    border-radius: 10px;
    background: rgba(0, 0, 0, 0.24);
    border: 1px solid var(--border);
    margin-bottom: 8px;
  }
  .chat-row {
    display: flex;
    flex-direction: column;
    gap: 3px;
  }
  .chat-row.user { align-items: flex-end; }
  .chat-row.assistant { align-items: flex-start; }
  .chat-bubble {
    max-width: 84%;
    padding: 9px 13px;
    border-radius: 14px;
    font-size: 13.5px;
    line-height: 1.42;
    white-space: pre-wrap;
    word-break: break-word;
  }
  .chat-row.user .chat-bubble {
    background: var(--accent);
    color: var(--on-accent);
    border-bottom-right-radius: 4px;
    font-weight: 600;
  }
  .chat-row.assistant .chat-bubble {
    background: var(--surface-2);
    color: var(--text);
    border: 1px solid var(--border);
    border-bottom-left-radius: 4px;
  }
  .chat-bubble.error {
    border-color: rgba(248, 113, 113, 0.55);
    color: #FCA5A5;
    background: rgba(248, 113, 113, 0.12);
  }
  .chat-bubble.thinking {
    color: var(--text-muted);
    font-style: italic;
  }
  .chat-meta {
    font-size: 10px;
    color: var(--text-muted);
    padding: 0 4px;
  }
  .chat-actions {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
    margin-top: 2px;
    max-width: 88%;
  }
  .chat-action-pill {
    font-size: 10px;
    padding: 2px 8px;
    border-radius: 999px;
    background: color-mix(in srgb, var(--accent) 18%, transparent);
    border: 1px solid color-mix(in srgb, var(--accent) 45%, transparent);
    color: var(--accent);
    font-weight: 600;
  }
  .chat-composer {
    display: flex;
    gap: 8px;
    align-items: center;
  }
  .chat-composer input { flex: 1; }
  .chat-empty {
    margin: auto 0;
    text-align: center;
    padding: 18px 8px;
    color: var(--text-muted);
    font-size: 12px;
  }
  .chat-play-btn {
    margin-top: 4px;
    padding: 4px 10px;
    font-size: 11px;
    border-radius: 999px;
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
    <button type="button" class="tab-btn active" id="tabBtnSettings" role="tab">Settings</button>
    <button type="button" class="tab-btn" id="tabBtnRemote" role="tab">Remote</button>
    <button type="button" class="tab-btn" id="tabBtnChannels" role="tab">Channels</button>
    <button type="button" class="tab-btn" id="tabBtnNetwork" role="tab">Network</button>
    <button type="button" class="tab-btn" id="tabBtnAssistant" role="tab">Assistant</button>
  </nav>

  <div id="panel-assistant" style="display:none">
    <section class="card">
      <div class="chat-head">
        <div>
          <h2 style="margin-bottom:2px">Assistant Chat</h2>
          <p class="hint" style="margin:0">Change channels, search upcoming guide times, or schedule reminders.</p>
        </div>
        <button type="button" class="small" id="btnAsstClear">Clear</button>
      </div>
      <div class="chat-model-bar">
        <span class="chip" id="asstModelSummary">Chat · STT · TTS</span>
        <span class="list-meta" id="asstStatus" style="margin-left:auto">Ready</span>
      </div>
      <div id="asstChatLog" class="chat-box"></div>
      <div class="pills" style="margin-bottom:10px">
        <button type="button" class="pill" data-asst-prompt="What live games are on right now?">Live sports</button>
        <button type="button" class="pill" data-asst-prompt="What's on my favorite channels right now?">Favorites now</button>
        <button type="button" class="pill" data-asst-prompt="What did they just say?">What did they say?</button>
        <button type="button" class="pill" data-asst-prompt="Switch to the previous channel">Previous ch</button>
        <button type="button" class="pill" data-asst-prompt="Set a 30 minute sleep timer">Sleep 30m</button>
        <button type="button" class="pill" data-asst-prompt="Restart this show">Restart show</button>
        <button type="button" class="pill" data-asst-prompt="Resume what I was watching">Resume VOD</button>
        <button type="button" class="pill" data-asst-prompt="Turn on AI captions">AI CC on</button>
      </div>
      <div class="chat-composer" style="margin-bottom:8px">
        <button type="button" class="small" id="btnAsstMic" title="Speak">🎤</button>
        <input type="text" id="asstTextInput" placeholder="Message your TV assistant…">
        <button type="button" class="primary small" id="btnAsstAsk">Send</button>
      </div>
      <div class="btn-row" style="margin-top:0;gap:14px;align-items:center">
        <label class="list-meta" style="display:flex;align-items:center;gap:6px;cursor:pointer">
          <input type="checkbox" id="asstSpeakTv" checked> Speak on TV
        </label>
        <label class="list-meta" style="display:flex;align-items:center;gap:6px;cursor:pointer">
          <input type="checkbox" id="asstPlayHere"> Play reply here
        </label>
        <label class="list-meta" style="display:flex;align-items:center;gap:6px;cursor:pointer">
          <input type="checkbox" id="asstIncludeScreen"> 📷 Screen
        </label>
        <button type="button" class="small" id="btnAsstGotoModels" style="margin-left:auto">Configure Models</button>
      </div>
      <div class="btn-row" style="margin-top:10px;border-top:1px solid var(--border);padding-top:10px;align-items:center">
        <span class="list-meta" id="feedbackSummaryBadge">LFM2 Feedback: 0 logged</span>
        <button type="button" class="small" id="btnFeedbackRefresh">Refresh Log</button>
        <a class="btn small" href="/api/assistant/feedback/export.jsonl" download="real_examples.jsonl" style="text-decoration:none">Export real_examples.jsonl</a>
        <button type="button" class="small danger" id="btnFeedbackClear">Clear Log</button>
      </div>
      <div id="feedbackList" style="margin-top:8px;max-height:220px;overflow-y:auto"></div>
    </section>

    <section class="card">
      <h2>Apps &amp; Deep-Link Shortcuts</h2>
      <p class="hint">Launch installed apps, open deep-link streams directly, or add custom shortcuts your assistant can call.</p>
      <div class="input-group" style="margin-bottom:8px">
        <input type="text" id="dlUriInput" placeholder="Deep link (e.g. channels://watch/channel/200 or https://www.mlb.com/tv/g12345)">
        <button type="button" class="primary small" id="btnDlOpen">Open</button>
      </div>
      <div id="dlMsg" style="margin-bottom:10px"></div>
      <label class="lbl">Installed Apps</label>
      <div class="pills" id="harnessAppsList" style="margin-bottom:12px"></div>
      <label class="lbl">Deep-Link Shortcuts (Built-in &amp; Custom)</label>
      <div id="harnessShortcutsList" style="margin-bottom:12px"></div>
      <div class="field" style="border-top:1px solid var(--border);padding-top:12px">
        <label class="lbl">Add Custom Shortcut</label>
        <div class="row2" style="margin-bottom:8px">
          <input type="text" id="scNameInput" placeholder="Name (e.g. Yankees Live)">
          <input type="text" id="scPkgInput" placeholder="Optional package ID">
        </div>
        <div class="input-group">
          <input type="text" id="scUriInput" placeholder="URI template (use {id}, {channel}, or {query})">
          <button type="button" class="primary small" id="btnAddShortcut">Save</button>
        </div>
      </div>
    </section>

    <section class="card">
      <h2>Show Reminders</h2>
      <p class="hint">Get an on-TV alert (and optional spoken reminder) right before a show starts.</p>
      <div id="asstRemindersList" style="margin-bottom:12px"></div>
      <div class="field" style="border-top:1px solid var(--border);padding-top:12px">
        <label class="lbl">Add Reminder Manually</label>
        <div class="row2" style="margin-bottom:8px">
          <input type="text" id="remShowTitle" placeholder="Show title">
          <input type="text" id="remChannelName" placeholder="Channel name (e.g. CNN)">
        </div>
        <div class="row2" style="margin-bottom:8px">
          <input type="number" id="remMinutesFromNow" min="1" max="10080" value="5" placeholder="Starts in (min)">
          <input type="number" id="remLeadMinutes" min="0" max="60" value="1" placeholder="Alert lead (min)">
        </div>
        <button type="button" class="primary small" id="btnAddReminder">Add Reminder</button>
      </div>
    </section>
  </div>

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
      <h2>AI Smart Tools</h2>
      <p class="hint">Zero-idle tools: X-Ray what's on screen, ask what to watch, or jump straight to a quote.</p>
      <div class="ctrl-grid" style="grid-template-columns:1fr 1fr;margin-bottom:10px">
        <button type="button" class="small" id="btnAiXRay">✦ Live X-Ray</button>
        <button type="button" class="small" id="btnAiCurate">✦ What to Watch?</button>
      </div>
      <div id="aiCuratorMoodRow" class="pills" style="margin-bottom:8px">
        <button type="button" class="pill active" data-curate-mood="">Surprise Me</button>
        <button type="button" class="pill" data-curate-mood="Live Sports">Sports</button>
        <button type="button" class="pill" data-curate-mood="Relaxing">Relaxing</button>
        <button type="button" class="pill" data-curate-mood="Action">Action</button>
        <button type="button" class="pill" data-curate-mood="Quick Watch">Quick</button>
      </div>
      <div id="aiToolOutput" class="list-meta" style="white-space:pre-wrap"></div>
      <img id="aiXRayThumb" alt="Analyzed video frame" style="display:none;width:100%;max-width:320px;border-radius:8px;border:1px solid rgba(255,255,255,0.14);margin-top:8px">
      <div id="aiCuratorList" style="display:flex;flex-direction:column;gap:6px;margin-top:8px"></div>
      <div style="display:flex;gap:8px;margin-top:12px">
        <input type="text" id="captionSearchInput" placeholder="Jump to quote or topic…" style="flex:1">
        <button type="button" class="small" id="btnCaptionSearch">Find</button>
      </div>
      <div id="captionSearchResults" style="display:flex;flex-direction:column;gap:6px;margin-top:8px"></div>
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
      <div class="ctrl-grid" style="grid-template-columns:repeat(3,1fr);margin-top:8px">
        <button type="button" id="btnRemoteAiCc" data-remote-action="toggle_ai_cc">AI CC: OFF</button>
        <button type="button" id="btnRemoteCc" data-remote-action="toggle_cc">CC: OFF</button>
        <button type="button" id="btnRemoteSkipAd" data-remote-action="skip_commercial">⏭ Skip Ad</button>
      </div>
      <div class="ctrl-grid" style="grid-template-columns:repeat(2,1fr);margin-top:8px">
        <button type="button" data-remote-action="tv_wake">☀ Wake TV (CEC)</button>
        <button type="button" data-remote-action="tv_sleep">⏾ Sleep TV (CEC)</button>
      </div>
    </section>

    <section class="card">
      <div class="chat-head" style="margin-bottom:8px">
        <h2 style="margin:0">Live TV Screen</h2>
        <div style="display:flex;gap:8px;align-items:center">
          <label class="list-meta" style="display:flex;align-items:center;gap:4px;cursor:pointer">
            <input type="checkbox" id="chkAutoScreen"> Auto 3s
          </label>
          <button type="button" class="small" id="btnRefreshScreen">Refresh</button>
        </div>
      </div>
      <div id="tvScreenWrap" style="text-align:center;background:#000;border-radius:10px;overflow:hidden;border:1px solid var(--border);min-height:80px;display:flex;align-items:center;justify-content:center">
        <img id="tvScreenImg" alt="TV screen preview" style="width:100%;height:auto;display:none">
        <span class="list-meta" id="tvScreenMsg">Tap Refresh to capture the TV screen (root).</span>
      </div>
    </section>

    <section class="card">
      <div class="chat-head" style="margin-bottom:8px">
        <h2 style="margin:0">Assistant Chat</h2>
        <button type="button" class="small" id="btnRemoteOpenChat">Full View →</button>
      </div>
      <div id="remoteChatLog" class="mini-chat-box"></div>
      <div class="chat-composer">
        <input type="text" id="remoteChatInput" placeholder="Ask to change channel, search guide, or set reminder…">
        <button type="button" class="primary small" id="btnRemoteChatSend">Send</button>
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
        <button type="button" data-remote-action="wifi">Wi-Fi</button>
        <button type="button" data-remote-action="settings">Settings</button>
        <button type="button" data-remote-action="tailscale">Tailscale</button>
        <button type="button" data-remote-action="assistant">Assistant</button>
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

    <section class="card" id="card-routines">
      <h2>One-Tap Routines</h2>
      <p class="hint">Run multi-step macros right from your phone or bind them to Fire TV remote app buttons.</p>
      <div class="btn-row" id="routinesList"></div>
    </section>

    <section class="card" id="card-automations">
      <h2>Watch Automations &amp; Cron Heartbeat</h2>
      <p class="hint">Proactive rules triggered by cron schedules, heartbeats, close games, game starts, or commercial break endings.</p>
      <div id="automationsList" style="display:flex;flex-direction:column;gap:8px;margin-bottom:10px"></div>
      <div class="row2">
        <div class="field"><label>Rule Name</label><input type="text" id="autoName" placeholder="e.g. Bedtime Cron"></div>
        <div class="field"><label>Trigger</label>
          <select id="autoTrigger">
            <option value="cron">Cron Schedule (5-field)</option>
            <option value="heartbeat">Heartbeat Interval</option>
            <option value="close_game">Close Game Alert</option>
            <option value="game_start">Game Start Alert</option>
            <option value="commercial_end">Commercial Break End</option>
          </select>
        </div>
        <div class="field"><label>Cron / Interval (mins)</label><input type="text" id="autoSchedule" placeholder="0 22 * * *  or  30"></div>
        <div class="field"><label>Team / League (optional)</label><input type="text" id="autoTeam" placeholder="e.g. Lakers or nfl"></div>
        <div class="field"><label>Action</label>
          <select id="autoAction">
            <option value="notify">Notify Banner (+TTS)</option>
            <option value="tune_channel">Tune Channel</option>
            <option value="tune_game">Tune Matching Game</option>
            <option value="run_routine">Run Routine</option>
            <option value="call_webhook">Call Webhook</option>
            <option value="ask_assistant">Ask Assistant</option>
            <option value="curate_tonight">Curate Tonight</option>
          </select>
        </div>
        <div class="field"><label>Action Arg / Prompt</label><input type="text" id="autoActionArg" placeholder="Message, channel, routine, webhook…"></div>
      </div>
      <div class="btn-row" style="margin-top:8px">
        <label style="display:flex;align-items:center;gap:6px;font-size:13px"><input type="checkbox" id="autoOneShot"> One-shot</label>
        <button type="button" class="primary small" id="btnAddAutomation">Save Automation</button>
      </div>
    </section>

    <section class="card" id="card-webhooks">
      <h2>Smart-Home Webhooks</h2>
      <p class="hint">Named HTTP webhooks (Home Assistant, Hue, ntfy). Tailnet URLs (100.x / *.ts.net) route over Tailscale automatically.</p>
      <div id="webhooksList" style="display:flex;flex-direction:column;gap:8px;margin-bottom:10px"></div>
      <div class="row2">
        <div class="field"><label>Name</label><input type="text" id="whName" placeholder="e.g. Movie Lights"></div>
        <div class="field"><label>Method</label>
          <select id="whMethod">
            <option value="POST">POST</option>
            <option value="GET">GET</option>
            <option value="PUT">PUT</option>
            <option value="PATCH">PATCH</option>
          </select>
        </div>
        <div class="field" style="grid-column:1 / -1"><label>URL</label><input type="text" id="whUrl" placeholder="http://homeassistant.local:8123/api/webhook/movie"></div>
        <div class="field" style="grid-column:1 / -1"><label>Body Template (optional JSON)</label><input type="text" id="whBody" placeholder='{"event":"{{value}}","channel":"{{channel}}"}'></div>
      </div>
      <div class="btn-row" style="margin-top:8px">
        <button type="button" class="primary small" id="btnAddWebhook">Save Webhook</button>
      </div>
    </section>

    <section class="card" id="card-soul">
      <h2>SOUL.md Personal Profile</h2>
      <p class="hint">Favorite teams, leagues, viewing taste, and tone used across Live Sports, Tonight Curator, X-Ray, and the Voice Assistant. You can also Taildrop a <code>SOUL.md</code> file to this TV.</p>
      <div id="soulTeamsBadges" style="display:flex;flex-wrap:wrap;gap:6px;margin-bottom:8px"></div>
      <textarea id="soulMarkdown" rows="9" style="width:100%;font-family:monospace;font-size:12px;border-radius:10px;padding:10px;background:rgba(0,0,0,0.35);color:#fff;border:1px solid rgba(255,255,255,0.16);box-sizing:border-box"></textarea>
      <div class="btn-row" style="margin-top:8px;justify-content:space-between;align-items:center">
        <span class="list-meta" id="soulStats">0 chars · ~0 tokens</span>
        <div class="btn-row">
          <button type="button" class="small" id="btnResetSoul">Reset Template</button>
          <button type="button" class="primary small" id="btnSaveSoul">Save SOUL.md</button>
        </div>
      </div>
    </section>
  </div>

  <div id="panel-channels" style="display:none">
    <section class="card">
      <h2>Live Channel Switcher</h2>
      <p class="hint">Search or filter channels and tune the TV straight from your phone.</p>
      <div class="input-group" style="margin-bottom:10px">
        <input type="text" id="chSearchInput" placeholder="Search channel name, number, or show…">
        <button type="button" class="small" id="btnChReload">Refresh</button>
      </div>
      <div class="pills" id="chFilterPills" style="margin-bottom:6px">
        <button type="button" class="pill active" data-ch-filter="all">All</button>
        <button type="button" class="pill" data-ch-filter="favorites">★ Favorites</button>
        <button type="button" class="pill" data-ch-filter="catchup">↺ Catch-Up</button>
      </div>
      <div class="field" style="margin-top:8px">
        <select class="sel" id="chCategorySelect" style="width:100%">
          <option value="all">All Categories</option>
        </select>
      </div>
      <div class="list-meta" id="chCountText">Loading channels…</div>
      <div class="ch-list" id="chList"></div>
    </section>
  </div>

  <div id="panel-network" style="display:none">
    <section class="card">
      <h2>Wi-Fi Manager</h2>
      <p class="hint">Swap Wi-Fi networks, type long hotel passwords from your phone, or open captive portal sign-in on TV.</p>
      <div id="portalAlert" class="portal-banner" style="display:none">
        <div class="list-title" style="color:#FDE68A">Hotel / Captive Portal Login Detected</div>
        <div class="list-meta" id="portalAlertUrl" style="margin:4px 0 8px"></div>
        <button type="button" class="primary small" id="btnOpenPortalTv">Open Login Page on TV</button>
      </div>
      <div id="netWifiStatus" class="list-item" style="margin-bottom:10px"></div>
      <div class="btn-row" style="margin-top:0;margin-bottom:12px">
        <button type="button" class="primary small" id="btnNetScan">Scan Nearby</button>
        <button type="button" class="small" id="btnNetTravelFallback">Try Travel Wi-Fi</button>
        <button type="button" class="small" id="btnNetSystemWifi">System Wi-Fi on TV</button>
        <button type="button" class="small" id="btnNetRefresh">Refresh</button>
      </div>
      <div id="netWifiMsg"></div>

      <div class="field" style="margin-top:12px">
        <label class="lbl">Join / Connect Network</label>
        <div class="row2" style="margin-bottom:8px">
          <input type="text" id="netSsidInput" placeholder="Network Name (SSID)">
          <select class="sel" id="netSecuritySelect">
            <option value="WPA2">WPA2</option>
            <option value="WPA3">WPA3</option>
            <option value="OPEN">Open (No Password)</option>
          </select>
        </div>
        <div class="input-group">
          <input type="password" id="netPassInput" placeholder="Wi-Fi Password">
          <button type="button" class="primary small" id="btnNetConnect">Connect</button>
        </div>
      </div>

      <div id="netSavedWrap" style="margin-top:14px;display:none">
        <label class="lbl">Saved Networks</label>
        <div id="netSavedList"></div>
      </div>

      <div id="netScannedWrap" style="margin-top:14px;display:none">
        <label class="lbl">Nearby Networks</label>
        <div id="netScannedList"></div>
      </div>
    </section>

    <section class="card">
      <h2>Connection Health Check</h2>
      <p class="hint">Checks Wi-Fi → Internet/Captive Portal → Tailscale → Xtream Server reachability.</p>
      <div class="btn-row" style="margin-top:0;margin-bottom:10px">
        <button type="button" class="primary small" id="btnRunDiag">Run Health Check</button>
        <span class="list-meta" id="diagSummary" style="align-self:center"></span>
      </div>
      <div id="diagSteps"></div>
    </section>

    <section class="card">
      <h2>Tailscale VPN</h2>
      <p class="hint">Quick status, HTTPS Web Portal, Exit Node, Service Discovery, Multi-Room TVs, Remote ADB &amp; Taildrop.</p>
      <div id="netTsBox" class="list-item" style="margin-bottom:10px"></div>
      <div id="netTsWebPortal" class="list-meta" style="margin-bottom:8px"></div>
      <div class="btn-row" style="margin-top:0;margin-bottom:12px">
        <button type="button" class="primary small" id="btnNetTsConnect">Connect</button>
        <button type="button" class="small" id="btnNetTsDisconnect">Disconnect</button>
        <button type="button" class="small danger" id="btnNetTsLogout">Sign Out</button>
        <button type="button" class="small" id="btnTsScanServices">Scan Services</button>
      </div>
      <div class="field" style="border-top:1px solid var(--border);padding-top:10px">
        <label class="lbl">Home Exit Node</label>
        <div class="input-group">
          <select class="sel" id="netTsExitSelect" style="flex:1">
            <option value="">Off (Direct Internet)</option>
          </select>
          <button type="button" class="small" id="btnTsApplyExit">Apply</button>
        </div>
      </div>
      <div class="toggle-row" style="border-top:1px solid var(--border);padding-top:10px">
        <div>
          <div class="list-title">Remote ADB over Tailscale (:5555)</div>
          <div class="list-meta" id="netTsAdbMeta">Off</div>
        </div>
        <label class="switch">
          <input type="checkbox" id="chkNetTsAdb">
          <span class="slider"></span>
        </label>
      </div>
      <div id="netTsServicesBox" style="margin-top:10px"></div>
      <div id="netTsPeersBox" style="margin-top:10px"></div>
      <div class="field" style="border-top:1px solid var(--border);padding-top:10px;margin-top:10px">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:6px">
          <label class="lbl" style="margin:0">Taildrop Inbox</label>
          <button type="button" class="small" id="btnTsRefreshDrop">Refresh</button>
        </div>
        <div id="netTsTaildropBox"></div>
      </div>
      <div id="netTsPowerMsg"></div>
    </section>

    <section class="card">
      <h2>Hotel Wi-Fi Power Tools (Root)</h2>
      <p class="hint">Spoof Wi-Fi MAC, configure Private DNS ad-blocking, or export saved Wi-Fi passwords.</p>
      <div id="netMacInfo" class="list-item" style="margin-bottom:10px">
        <div>
          <div class="list-title">Wi-Fi MAC Address</div>
          <div class="list-meta" id="netMacSummary">Loading…</div>
        </div>
      </div>
      <div class="input-group" style="margin-bottom:8px">
        <input type="text" id="netMacInput" placeholder="02:aa:bb:cc:dd:ee">
        <button type="button" class="small" id="btnNetMacRandom">Randomize</button>
      </div>
      <div class="btn-row" style="margin-top:0;margin-bottom:12px">
        <button type="button" class="primary small" id="btnNetMacApply">Apply MAC</button>
        <button type="button" class="small" id="btnNetMacRestore">Restore Factory</button>
      </div>
      <div class="list-meta" style="margin-bottom:10px">Warning: changing the Wi-Fi MAC briefly disconnects Wi-Fi and may assign a new DHCP IP.</div>
      <div id="netMacMsg"></div>

      <div class="field" style="border-top:1px solid var(--border);padding-top:12px;margin-top:10px">
        <label class="lbl">Private DNS / Ad-Blocker</label>
        <div class="pills" style="margin-bottom:8px">
          <button type="button" class="pill" data-dns-preset="">Off</button>
          <button type="button" class="pill" data-dns-preset="dns.adguard-dns.com">AdGuard</button>
          <button type="button" class="pill" data-dns-preset="one.one.one.one">Cloudflare</button>
          <button type="button" class="pill" data-dns-preset="dns.quad9.net">Quad9</button>
        </div>
        <div class="input-group">
          <input type="text" id="netDnsInput" placeholder="dns.adguard-dns.com (blank = off)">
          <button type="button" class="primary small" id="btnNetDnsApply">Apply DNS</button>
        </div>
        <div id="netDnsMsg"></div>
      </div>

      <div class="field" style="border-top:1px solid var(--border);padding-top:12px;margin-top:10px">
        <label class="lbl">Saved Wi-Fi Passwords (Backup)</label>
        <div class="btn-row" style="margin-top:0;margin-bottom:8px">
          <button type="button" class="small" id="btnRevealWifiCreds">Reveal Saved Passwords</button>
          <button type="button" class="small" id="btnDownloadWifiCreds" style="display:none">Download JSON</button>
        </div>
        <div id="netWifiCredsBox"></div>
      </div>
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
    <div class="field" style="margin-top:14px">
      <label class="lbl" for="f-sidebarName">Sidebar Name</label>
      <div class="input-group">
        <input id="f-sidebarName" data-setting-key="sidebarName" type="text" maxlength="24" placeholder="xtream" autocomplete="off">
        <button type="button" class="small" id="btnSaveBrand">Save Name</button>
      </div>
    </div>
    <div class="field">
      <label class="lbl">Sidebar Icon</label>
      <div class="pills" id="f-sidebarIcon" data-setting-key="sidebarIcon"></div>
    </div>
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
      <label class="lbl">Stream Buffer Profile</label>
      <div class="pills" id="f-bufferProfile" data-setting-key="bufferProfile"></div>
    </div>
    <div class="field">
      <label class="lbl">AI Caption Model</label>
      <div class="pills" id="f-aiCaptionModel" data-setting-key="aiCaptionModel"></div>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Preload AI Caption Engine on Launch</div>
        <div class="list-meta">Warm the downloaded AI CC model in the background at startup so AI CC starts instantly (~100 MB RAM)</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-preloadAiCaptionEngine" data-setting-key="preloadAiCaptionEngine">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Always-On AI CC Engine (Background Harness)</div>
        <div class="list-meta">Keep transcribing silently for the assistant, quote recall, highlights, and commercial detection even when subtitles are hidden</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-aiCcAlwaysListen" data-setting-key="aiCcAlwaysListen">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">AI CC Commercial Detection</div>
        <div class="list-meta">Detect ad breaks via AI CC phrases, audio splice dips, and SCTE-35 markers</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-commercialDetectionEnabled" data-setting-key="commercialDetectionEnabled">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Auto-Skip Detected Commercials</div>
        <div class="list-meta">Automatically skip marked or detected ad breaks on Catch-Up, Movies, and Series</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-autoSkipCommercials" data-setting-key="autoSkipCommercials">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Auto-Mute Live TV Commercials</div>
        <div class="list-meta">Mute live TV during detected ad breaks and unmute when the show returns</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-autoMuteCommercials" data-setting-key="autoMuteCommercials">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Live TV Timeshift Buffer</div>
        <div class="list-meta">Record a bounded local ring buffer (~256 MB) so Live TV can pause, rewind, and skip ads</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-liveTimeshiftEnabled" data-setting-key="liveTimeshiftEnabled">
        <span class="slider"></span>
      </label>
    </div>
    <div class="field" style="margin-top:8px">
      <label class="lbl">Smart Audio Profile (5.1 → 2.1 Dialogue Boost &amp; Night Mode)</label>
      <div class="pills" id="f-smartAudioProfile" data-setting-key="smartAudioProfile"></div>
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
    <div class="toggle-row">
      <div>
        <div class="list-title">Crunch-Time Sports Alerts</div>
        <div class="list-meta">Show a dismissible alert toast in fullscreen playback when a live game gets close late</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-crunchTimeAlertsEnabled" data-setting-key="crunchTimeAlertsEnabled">
        <span class="slider"></span>
      </label>
    </div>
  </section>

  <section class="card" id="card-captions">
    <h2>Closed Captioning Style &amp; Position</h2>
    <p class="hint">Applies live to both on-device AI captions and native broadcast subtitles.</p>
    <div id="captionPreviewStage" style="position:relative;height:96px;border-radius:10px;background:linear-gradient(180deg,#1a1d26,#0e1016);border:1px solid rgba(255,255,255,0.14);margin-bottom:14px;display:flex;justify-content:center;align-items:flex-end;padding:10px 16px;">
      <div id="captionPreviewBox" style="padding:4px 12px;border-radius:6px;font-weight:600;color:#FFFFFF;background:rgba(0,0,0,0.78);font-size:15px;">Live captions appear right here.</div>
    </div>
    <div class="field">
      <label class="lbl">Caption Text Color</label>
      <div class="pills" id="f-captionTextColor" data-setting-key="captionTextColor"></div>
    </div>
    <div class="field">
      <label class="lbl">Caption Background</label>
      <div class="pills" id="f-captionBackgroundStyle" data-setting-key="captionBackgroundStyle"></div>
    </div>
    <div class="field">
      <label class="lbl">Caption Position</label>
      <div class="pills" id="f-captionPosition" data-setting-key="captionPosition"></div>
    </div>
    <div class="field">
      <label class="lbl">Caption Text Size</label>
      <div class="pills" id="f-captionTextSize" data-setting-key="captionTextSize"></div>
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
        <div class="list-title">Remote ADB over Tailscale (:5555)</div>
        <div class="list-meta">Expose ADB inside your tailnet for remote updates &amp; debugging</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-tailscaleRemoteAdb" data-setting-key="tailscaleRemoteAdb">
        <span class="slider"></span>
      </label>
    </div>
    <div class="field" style="margin-top:8px">
      <label class="lbl" for="f-tailscaleExitNode">Tailscale Exit Node</label>
      <input id="f-tailscaleExitNode" data-setting-key="tailscaleExitNode" type="text" placeholder="Hostname, IP, or node ID (blank = off)" autocomplete="off">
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

  <section class="card" id="card-travel">
    <h2>Travel &amp; Startup</h2>
    <p class="hint">Hands-off hotel boot behavior and fallback Wi-Fi priority.</p>
    <div class="toggle-row">
      <div>
        <div class="list-title">Auto-Connect Tailscale on Boot</div>
        <div class="list-meta">Automatically connect embedded Tailscale when Wi-Fi comes online</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-autoStartTailscale" data-setting-key="autoStartTailscale">
        <span class="slider"></span>
      </label>
    </div>
    <div class="toggle-row" style="border-top:1px solid var(--border);padding-top:10px">
      <div>
        <div class="list-title">Boot to Last Watched Channel</div>
        <div class="list-meta">Auto-tune your last live channel 3 seconds after launch</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-bootToLastChannel" data-setting-key="bootToLastChannel">
        <span class="slider"></span>
      </label>
    </div>
    <div class="field" style="border-top:1px solid var(--border);padding-top:12px;margin-top:8px">
      <label class="lbl">Travel Wi-Fi Priority SSIDs</label>
      <div class="chips" id="f-travelWifiPriority" data-setting-key="travelWifiPriority"></div>
      <div class="input-group">
        <input type="text" id="travelSsidInput" placeholder="e.g. GL-MT3000-Travel or MyPhoneHotspot">
        <button type="button" class="small" id="btnAddTravelSsid">Add</button>
        <button type="button" class="small danger" id="btnClearTravelSsids">Clear</button>
      </div>
    </div>
  </section>

  <section class="card" id="card-assistant-settings">
    <h2>Voice Assistant (OpenAI API)</h2>
    <p class="hint">Connect any OpenAI-compatible API for conversation, Speech-to-Text (STT), and Text-to-Speech (TTS).</p>
    <div class="field">
      <label class="lbl" for="f-assistantBaseUrl">API Base URL</label>
      <input id="f-assistantBaseUrl" data-setting-key="assistantBaseUrl" type="url" placeholder="https://api.openai.com/v1" autocomplete="off">
    </div>
    <div class="field">
      <label class="lbl" for="f-assistantApiKey">API Key</label>
      <div class="input-group">
        <input id="f-assistantApiKey" data-setting-key="assistantApiKey" type="password" placeholder="Optional for local servers" autocomplete="off">
        <button type="button" class="small" id="btnToggleAsstKey">Show</button>
      </div>
    </div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-assistantChatModel">Conversation Model</label>
        <input id="f-assistantChatModel" data-setting-key="assistantChatModel" type="text" placeholder="gpt-4o-mini" autocomplete="off">
      </div>
      <div class="field">
        <label class="lbl" for="f-assistantSttModel">STT Model</label>
        <input id="f-assistantSttModel" data-setting-key="assistantSttModel" type="text" placeholder="whisper-1" autocomplete="off">
      </div>
    </div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-assistantTtsModel">TTS Model</label>
        <input id="f-assistantTtsModel" data-setting-key="assistantTtsModel" type="text" placeholder="tts-1" autocomplete="off">
      </div>
      <div class="field">
        <label class="lbl" for="f-assistantTtsVoice">TTS Voice</label>
        <input id="f-assistantTtsVoice" data-setting-key="assistantTtsVoice" type="text" placeholder="alloy" autocomplete="off">
      </div>
    </div>
    <div class="field">
      <label class="lbl" for="f-assistantVisionModel">Vision Model (optional · blank = use Conversation Model)</label>
      <input id="f-assistantVisionModel" data-setting-key="assistantVisionModel" type="text" placeholder="e.g. gemini-2.5-flash" autocomplete="off">
    </div>
    <div class="btn-row">
      <button type="button" class="primary small" id="btnSaveAssistant">Save Assistant</button>
      <button type="button" class="small" id="btnFetchAsstModels">Fetch Models</button>
      <button type="button" class="small" id="btnUseLocalLlm">Chat: On-Device (LFM2)</button>
      <button type="button" class="small" id="btnUseLocalTts">TTS: On-Device (Piper)</button>
      <button type="button" class="small" id="btnUseSystemTts">TTS: System (Android)</button>
      <button type="button" class="small" id="btnUseLocalStt">STT: On-Device (AI CC)</button>
      <button type="button" class="small" id="btnUseSystemStt">STT: System (Android)</button>
    </div>
    <div class="btn-row" style="margin-top:8px">
      <button type="button" class="small" id="btnTestLocalTts">Test Piper Voice</button>
      <button type="button" class="small" id="btnTestSystemTts">Test System Voice</button>
      <button type="button" class="small danger" id="btnDeleteLocalTts">Delete Piper TTS</button>
      <span class="list-meta" id="localTtsStatus" style="align-self:center"></span>
    </div>
    <div class="field" style="margin-top:10px">
      <label class="lbl" for="f-assistantLocalModelUrl">On-Device LLM GGUF URL (LFM2-350M / 700M)</label>
      <input id="f-assistantLocalModelUrl" data-setting-key="assistantLocalModelUrl" type="url" placeholder="https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_K_M.gguf" autocomplete="off">
    </div>
    <div class="btn-row" style="margin-top:6px">
      <button type="button" class="small" id="btnPresetLfm25Vl">LFM2.5-VL-450M (+Vision)</button>
      <button type="button" class="small" id="btnPresetLfm25">LFM2.5-350M</button>
      <button type="button" class="small" id="btnPresetLfm350">LFM2-350M (Legacy)</button>
      <button type="button" class="small" id="btnPresetLfm700">LFM2-700M (64-bit)</button>
      <button type="button" class="primary small" id="btnDownloadLocalLlm">Download GGUF</button>
      <button type="button" class="small" id="btnDownloadMmproj">Download mmproj</button>
      <button type="button" class="small" id="btnTestLocalLlm">Test Local LLM</button>
      <button type="button" class="small" id="btnStopLocalLlm">Unload RAM</button>
      <button type="button" class="small danger" id="btnDeleteLocalLlm">Delete GGUF</button>
      <span class="list-meta" id="localLlmStatus" style="align-self:center"></span>
    </div>
    <div class="field" style="margin-top:10px">
      <label class="lbl" for="f-assistantCustomPrompt">Custom Instructions</label>
      <input id="f-assistantCustomPrompt" data-setting-key="assistantCustomPrompt" type="text" placeholder="e.g. When I say the game, check MLB or ESPN" autocomplete="off">
    </div>
    <div class="toggle-row">
      <div>
        <div class="list-title">Log Voice Turns for LFM2 Fine-Tune</div>
        <div class="list-meta">Keep turns locally so you can rate them and export real_examples.jsonl for Colab</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-assistantFeedbackLogging" data-setting-key="assistantFeedbackLogging">
        <span class="slider"></span>
      </label>
    </div>
    <div id="asstModelChips" class="chips" style="margin-top:8px"></div>
    <div id="asstSettingsMsg"></div>
  </section>

  <section class="card" id="card-root-tools">
    <h2>Root Power Tools (Health, Memory &amp; Button Remap)</h2>
    <p class="hint">Hardware telemetry, ZRAM/swappiness tuning, Private DNS, and Fire TV remote button remapping.</p>
    <div id="rootHealthBox" class="list-item" style="margin-bottom:10px">
      <div>
        <div class="list-title" id="rootHealthTitle">Loading hardware health…</div>
        <div class="list-meta" id="rootHealthMeta">—</div>
      </div>
    </div>
    <div class="btn-row" style="margin-top:0;margin-bottom:14px">
      <button type="button" class="small" id="btnRootRefresh">Refresh Health</button>
      <button type="button" class="primary small" id="btnRootKillBg">Kill Background Apps</button>
      <button type="button" class="small" id="btnRootZram1g">Set ZRAM 1 GB</button>
      <button type="button" class="small danger" id="btnRootReboot">Reboot Stick</button>
    </div>
    <div id="rootHealthMsg"></div>

    <div class="field" style="border-top:1px solid var(--border);padding-top:12px;margin-top:12px">
      <label class="lbl">OTA Self-Updater (Root · GitHub Releases)</label>
      <div class="row2">
        <div class="field">
          <label class="lbl" for="f-otaGithubRepo">GitHub Repo (owner/repo)</label>
          <input id="f-otaGithubRepo" data-setting-key="otaGithubRepo" type="text" placeholder="kevingailey/xtream-tv-launcher" autocomplete="off">
        </div>
        <div class="field">
          <label class="lbl" for="f-otaGithubToken">GitHub PAT (Private Repo)</label>
          <input id="f-otaGithubToken" data-setting-key="otaGithubToken" type="password" placeholder="Optional for public repos" autocomplete="off">
        </div>
      </div>
      <div class="btn-row" style="margin-top:4px">
        <button type="button" class="small" id="btnOtaCheck">Check for Update</button>
        <button type="button" class="primary small" id="btnOtaInstall">Install Latest</button>
        <span class="list-meta" id="otaStatus" style="align-self:center"></span>
      </div>
    </div>
    <div class="field" style="margin-top:10px">
      <label class="lbl" for="f-webSettingsPin">Web Settings PIN (Hotel Wi-Fi Lock · blank = open)</label>
      <input id="f-webSettingsPin" data-setting-key="webSettingsPin" type="password" placeholder="Optional PIN for /api/* access" autocomplete="off">
    </div>

    <div class="field" style="border-top:1px solid var(--border);padding-top:12px;margin-top:10px">
      <label class="lbl">Memory Swappiness Profile</label>
      <div class="pills" id="f-swappinessProfile" data-setting-key="swappinessProfile"></div>
    </div>

    <div class="field">
      <label class="lbl" for="f-privateDnsHost">Private DNS / Ad Blocker Hostname</label>
      <div class="input-group">
        <input id="f-privateDnsHost" data-setting-key="privateDnsHost" type="text" placeholder="dns.adguard-dns.com (blank = off)" autocomplete="off">
        <button type="button" class="small" id="btnSettingsDnsApply">Apply</button>
      </div>
    </div>

    <div class="toggle-row" style="border-top:1px solid var(--border);padding-top:12px">
      <div>
        <div class="list-title">Remap Fire TV Remote Buttons</div>
        <div class="list-meta">Intercept Alexa, Live TV, and branded app buttons via root getevent</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-buttonRemapEnabled" data-setting-key="buttonRemapEnabled">
        <span class="slider"></span>
      </label>
    </div>
    <div class="list-meta" id="rootRemapStatus" style="margin-bottom:10px">Remapper inactive</div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-remapAlexaAction">Alexa / Voice Button</label>
        <select class="sel" style="width:100%" id="f-remapAlexaAction" data-setting-key="remapAlexaAction"></select>
      </div>
      <div class="field">
        <label class="lbl" for="f-remapLiveTvAction">Live TV Button</label>
        <select class="sel" style="width:100%" id="f-remapLiveTvAction" data-setting-key="remapLiveTvAction"></select>
      </div>
    </div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-remapApp1Action">App 1 (Prime Video)</label>
        <select class="sel" style="width:100%" id="f-remapApp1Action" data-setting-key="remapApp1Action"></select>
      </div>
      <div class="field">
        <label class="lbl" for="f-remapApp2Action">App 2 (Netflix)</label>
        <select class="sel" style="width:100%" id="f-remapApp2Action" data-setting-key="remapApp2Action"></select>
      </div>
    </div>
    <div class="row2">
      <div class="field">
        <label class="lbl" for="f-remapApp3Action">App 3 (Disney+)</label>
        <select class="sel" style="width:100%" id="f-remapApp3Action" data-setting-key="remapApp3Action"></select>
      </div>
      <div class="field">
        <label class="lbl" for="f-remapApp4Action">App 4 (Hulu)</label>
        <select class="sel" style="width:100%" id="f-remapApp4Action" data-setting-key="remapApp4Action"></select>
      </div>
    </div>

    <div class="toggle-row" style="border-top:1px solid var(--border);padding-top:12px;margin-top:6px">
      <div>
        <div class="list-title">Trim Idle Amazon Apps on Boot</div>
        <div class="list-meta">Force-stop background Amazon launchers/promos at startup for snappier navigation</div>
      </div>
      <label class="switch">
        <input type="checkbox" id="f-trimAmazonAppsOnBoot" data-setting-key="trimAmazonAppsOnBoot">
        <span class="slider"></span>
      </label>
    </div>
    <div class="btn-row" style="margin-top:4px;margin-bottom:8px">
      <button type="button" class="small" id="btnAmazonTrimNow">Trim Amazon Now</button>
      <button type="button" class="small danger" id="btnAmazonDisableBloat">Disable Safe Bloat</button>
      <button type="button" class="small" id="btnAmazonEnableBloat">Re-enable Bloat</button>
      <button type="button" class="small primary" id="btnTurboOptimize">Turbo Optimize (AOT + 0.25x)</button>
    </div>
    <div class="list-meta" id="amazonBloatSummary"></div>
  </section>

  <section class="card" id="card-backup">
    <h2>Backup &amp; Restore</h2>
    <p class="hint">Export all settings to JSON or restore them onto a fresh travel stick.</p>
    <div class="btn-row" style="margin-top:0">
      <a class="btn primary small" href="/api/backup" download="xtream-tv-settings-backup.json">Download Backup JSON</a>
      <label class="btn small file-btn">Restore from JSON
        <input type="file" id="restoreFileInput" accept=".json,application/json">
      </label>
    </div>
    <div id="backupResult"></div>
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
  const _origFetch = window.fetch.bind(window);
  let _webPin = localStorage.getItem("xtream_web_pin") || "";
  if (appState.pinRequired && !_webPin) {
    const entered = prompt("Enter Web Settings PIN:") || "";
    _webPin = entered.trim();
    if (_webPin) localStorage.setItem("xtream_web_pin", _webPin);
  }
  window.fetch = function(input, init) {
    const opts = Object.assign({}, init || {});
    if (_webPin) {
      opts.headers = Object.assign({}, opts.headers || {}, { "X-Xtream-Pin": _webPin });
    }
    return _origFetch(input, opts).then(resp => {
      if (resp.status === 401) {
        const retryPin = prompt("PIN required or incorrect. Enter Web Settings PIN:") || "";
        _webPin = retryPin.trim();
        if (_webPin) {
          localStorage.setItem("xtream_web_pin", _webPin);
          opts.headers = Object.assign({}, opts.headers || {}, { "X-Xtream-Pin": _webPin });
          return _origFetch(input, opts);
        }
      }
      return resp;
    });
  };
  let draft = deepClone(appState.settings || {});
  const HANDLED_KEYS = new Set([
    "serverUrl", "username", "password", "tintColor", "sidebarName", "sidebarIcon", "streamFormat",
    "catchUpFormat", "bufferProfile", "aiCaptionModel", "preloadAiCaptionEngine", "aiCcAlwaysListen",
    "commercialDetectionEnabled", "autoSkipCommercials", "autoMuteCommercials",
    "liveTimeshiftEnabled", "smartAudioProfile", "assistantFeedbackLogging",
    "otaGithubRepo", "otaGithubToken", "webSettingsPin",
    "captionTextColor", "captionBackgroundStyle", "captionPosition", "captionTextSize",
    "previewDwellMs", "mutePreview", "rowOrder",
    "hiddenRowIds", "favoriteChannelIds", "demoMode",
    "autoStartTailscale", "bootToLastChannel", "travelWifiPriority",
    "assistantBaseUrl", "assistantApiKey", "assistantChatModel",
    "assistantSttModel", "assistantTtsModel", "assistantTtsVoice", "assistantLocalModelUrl", "assistantVisionModel",
    "privateDnsHost", "swappinessProfile", "buttonRemapEnabled",
    "remapAlexaAction", "remapLiveTvAction",
    "remapApp1Action", "remapApp2Action", "remapApp3Action", "remapApp4Action",
    "assistantCustomPrompt", "trimAmazonAppsOnBoot",
    "tailscaleRemoteAdb", "tailscaleExitNode", "crunchTimeAlertsEnabled"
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

  function renderTravelWifi() {
    const box = document.getElementById("f-travelWifiPriority");
    if (!box) return;
    box.innerHTML = "";
    const list = Array.isArray(draft.travelWifiPriority) ? draft.travelWifiPriority : [];
    if (list.length === 0) {
      const m = document.createElement("span");
      m.className = "list-meta";
      m.textContent = "No priority travel networks added yet.";
      box.appendChild(m);
      return;
    }
    list.forEach(ssid => {
      const chip = document.createElement("span");
      chip.className = "chip";
      const lbl = document.createElement("span");
      lbl.textContent = ssid;
      const rm = document.createElement("button");
      rm.type = "button";
      rm.textContent = "×";
      rm.onclick = () => {
        draft.travelWifiPriority = list.filter(x => x !== ssid);
        renderTravelWifi();
        patchSettings({ travelWifiPriority: draft.travelWifiPriority });
      };
      chip.appendChild(lbl);
      chip.appendChild(rm);
      box.appendChild(chip);
    });
  }

  function renderAll() {
    applyTheme(draft.tintColor);
    renderConnectionBadge();
    document.getElementById("f-serverUrl").value = draft.serverUrl || "";
    document.getElementById("f-username").value = draft.username || "";
    document.getElementById("f-password").value = draft.password || "";
    document.getElementById("f-sidebarName").value = draft.sidebarName || "xtream";
    document.getElementById("f-mutePreview").checked = Boolean(draft.mutePreview);
    document.getElementById("f-crunchTimeAlertsEnabled").checked = Boolean(draft.crunchTimeAlertsEnabled);
    document.getElementById("f-preloadAiCaptionEngine").checked = Boolean(draft.preloadAiCaptionEngine);
    document.getElementById("f-aiCcAlwaysListen").checked = Boolean(draft.aiCcAlwaysListen);
    document.getElementById("f-commercialDetectionEnabled").checked = Boolean(draft.commercialDetectionEnabled);
    document.getElementById("f-autoSkipCommercials").checked = Boolean(draft.autoSkipCommercials);
    document.getElementById("f-autoMuteCommercials").checked = Boolean(draft.autoMuteCommercials);
    document.getElementById("f-liveTimeshiftEnabled").checked = Boolean(draft.liveTimeshiftEnabled);
    document.getElementById("f-assistantFeedbackLogging").checked = Boolean(draft.assistantFeedbackLogging);
    document.getElementById("f-otaGithubRepo").value = draft.otaGithubRepo || "";
    document.getElementById("f-otaGithubToken").value = draft.otaGithubToken || "";
    document.getElementById("f-webSettingsPin").value = draft.webSettingsPin || "";
    document.getElementById("f-demoMode").checked = Boolean(draft.demoMode);
    document.getElementById("f-autoStartTailscale").checked = Boolean(draft.autoStartTailscale);
    document.getElementById("f-bootToLastChannel").checked = Boolean(draft.bootToLastChannel);
    document.getElementById("f-assistantBaseUrl").value = draft.assistantBaseUrl || "";
    document.getElementById("f-assistantApiKey").value = draft.assistantApiKey || "";
    document.getElementById("f-assistantChatModel").value = draft.assistantChatModel || "";
    document.getElementById("f-assistantSttModel").value = draft.assistantSttModel || "";
    document.getElementById("f-assistantTtsModel").value = draft.assistantTtsModel || "";
    document.getElementById("f-assistantTtsVoice").value = draft.assistantTtsVoice || "";
    document.getElementById("f-assistantLocalModelUrl").value = draft.assistantLocalModelUrl || "";
    document.getElementById("f-assistantVisionModel").value = draft.assistantVisionModel || "";
    document.getElementById("f-assistantCustomPrompt").value = draft.assistantCustomPrompt || "";
    document.getElementById("f-privateDnsHost").value = draft.privateDnsHost || "";
    document.getElementById("f-buttonRemapEnabled").checked = Boolean(draft.buttonRemapEnabled);
    document.getElementById("f-trimAmazonAppsOnBoot").checked = Boolean(draft.trimAmazonAppsOnBoot);
    document.getElementById("f-tailscaleRemoteAdb").checked = Boolean(draft.tailscaleRemoteAdb);
    document.getElementById("f-tailscaleExitNode").value = draft.tailscaleExitNode || "";
    renderPills("f-tintColor", "tintColor");
    renderPills("f-sidebarIcon", "sidebarIcon");
    renderPills("f-streamFormat", "streamFormat");
    renderPills("f-catchUpFormat", "catchUpFormat");
    renderPills("f-bufferProfile", "bufferProfile");
    renderPills("f-aiCaptionModel", "aiCaptionModel");
    renderPills("f-smartAudioProfile", "smartAudioProfile");
    renderPills("f-captionTextColor", "captionTextColor");
    renderPills("f-captionBackgroundStyle", "captionBackgroundStyle");
    renderPills("f-captionPosition", "captionPosition");
    renderPills("f-captionTextSize", "captionTextSize");
    renderCaptionPreview();
    renderPills("f-previewDwellMs", "previewDwellMs", v => Number(v));
    renderPills("f-swappinessProfile", "swappinessProfile");
    ["remapAlexaAction", "remapLiveTvAction", "remapApp1Action", "remapApp2Action", "remapApp3Action", "remapApp4Action"].forEach(k => {
      renderRemapSelect("f-" + k, k);
    });
    renderRows();
    renderFavorites();
    renderTravelWifi();
    renderTailscale();
    renderExtraSchemaFields();
  }

  function renderCaptionPreview() {
    const stage = document.getElementById("captionPreviewStage");
    const box = document.getElementById("captionPreviewBox");
    if (!stage || !box) return;
    const colorMap = { WHITE:"#FFFFFF", YELLOW:"#FACC15", CYAN:"#38BDF8", GREEN:"#4ADE80", AMBER:"#FBBF24", MAGENTA:"#F472B6" };
    const bgMap = {
      SEMI_BLACK: "rgba(0,0,0,0.78)",
      SOLID_BLACK: "#000000",
      LIGHT_BLACK: "rgba(0,0,0,0.45)",
      NONE_OUTLINE: "transparent",
      NAVY_GLASS: "rgba(11,19,36,0.80)"
    };
    const sizeMap = { SMALL: "12px", MEDIUM: "15px", LARGE: "18px", EXTRA_LARGE: "21px" };
    const pos = draft.captionPosition || "BOTTOM";
    const bg = draft.captionBackgroundStyle || "SEMI_BLACK";
    box.style.color = colorMap[draft.captionTextColor] || "#FFFFFF";
    box.style.background = bgMap[bg] || "rgba(0,0,0,0.78)";
    box.style.fontSize = sizeMap[draft.captionTextSize] || "15px";
    box.style.textShadow = bg === "NONE_OUTLINE" ? "1.5px 1.5px 3px #000, -1px -1px 2px #000" : "0 1px 2px rgba(0,0,0,0.6)";
    stage.style.alignItems = (pos === "TOP" || pos === "TOP_LOWER") ? "flex-start" : "flex-end";
    stage.style.paddingTop = pos === "TOP_LOWER" ? "26px" : "10px";
    stage.style.paddingBottom = pos === "BOTTOM_HIGH" ? "26px" : "10px";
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

  document.getElementById("btnSaveBrand").onclick = () => {
    draft.sidebarName = document.getElementById("f-sidebarName").value;
    patchSettings({ sidebarName: draft.sidebarName });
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
  document.getElementById("f-crunchTimeAlertsEnabled").onchange = (e) => {
    draft.crunchTimeAlertsEnabled = e.target.checked;
    patchSettings({ crunchTimeAlertsEnabled: draft.crunchTimeAlertsEnabled });
  };

  document.getElementById("f-preloadAiCaptionEngine").onchange = (e) => {
    draft.preloadAiCaptionEngine = e.target.checked;
    patchSettings({ preloadAiCaptionEngine: draft.preloadAiCaptionEngine });
  };
  document.getElementById("f-aiCcAlwaysListen").onchange = (e) => {
    draft.aiCcAlwaysListen = e.target.checked;
    patchSettings({ aiCcAlwaysListen: draft.aiCcAlwaysListen });
  };
  document.getElementById("f-commercialDetectionEnabled").onchange = (e) => {
    draft.commercialDetectionEnabled = e.target.checked;
    patchSettings({ commercialDetectionEnabled: draft.commercialDetectionEnabled });
  };
  document.getElementById("f-autoSkipCommercials").onchange = (e) => {
    draft.autoSkipCommercials = e.target.checked;
    patchSettings({ autoSkipCommercials: draft.autoSkipCommercials });
  };
  document.getElementById("f-autoMuteCommercials").onchange = (e) => {
    draft.autoMuteCommercials = e.target.checked;
    patchSettings({ autoMuteCommercials: draft.autoMuteCommercials });
  };
  document.getElementById("f-liveTimeshiftEnabled").onchange = (e) => {
    draft.liveTimeshiftEnabled = e.target.checked;
    patchSettings({ liveTimeshiftEnabled: draft.liveTimeshiftEnabled });
  };
  document.getElementById("f-assistantFeedbackLogging").onchange = (e) => {
    draft.assistantFeedbackLogging = e.target.checked;
    patchSettings({ assistantFeedbackLogging: draft.assistantFeedbackLogging });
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
    draft.sidebarName = document.getElementById("f-sidebarName").value;
    draft.mutePreview = document.getElementById("f-mutePreview").checked;
    draft.crunchTimeAlertsEnabled = document.getElementById("f-crunchTimeAlertsEnabled").checked;
    draft.preloadAiCaptionEngine = document.getElementById("f-preloadAiCaptionEngine").checked;
    draft.aiCcAlwaysListen = document.getElementById("f-aiCcAlwaysListen").checked;
    draft.commercialDetectionEnabled = document.getElementById("f-commercialDetectionEnabled").checked;
    draft.autoSkipCommercials = document.getElementById("f-autoSkipCommercials").checked;
    draft.autoMuteCommercials = document.getElementById("f-autoMuteCommercials").checked;
    draft.liveTimeshiftEnabled = document.getElementById("f-liveTimeshiftEnabled").checked;
    draft.assistantFeedbackLogging = document.getElementById("f-assistantFeedbackLogging").checked;
    draft.otaGithubRepo = document.getElementById("f-otaGithubRepo").value;
    draft.otaGithubToken = document.getElementById("f-otaGithubToken").value;
    draft.webSettingsPin = document.getElementById("f-webSettingsPin").value;
    draft.demoMode = document.getElementById("f-demoMode").checked;
    draft.autoStartTailscale = document.getElementById("f-autoStartTailscale").checked;
    draft.bootToLastChannel = document.getElementById("f-bootToLastChannel").checked;
    draft.assistantBaseUrl = document.getElementById("f-assistantBaseUrl").value;
    draft.assistantApiKey = document.getElementById("f-assistantApiKey").value;
    draft.assistantChatModel = document.getElementById("f-assistantChatModel").value;
    draft.assistantSttModel = document.getElementById("f-assistantSttModel").value;
    draft.assistantTtsModel = document.getElementById("f-assistantTtsModel").value;
    draft.assistantTtsVoice = document.getElementById("f-assistantTtsVoice").value;
    draft.assistantLocalModelUrl = document.getElementById("f-assistantLocalModelUrl").value;
    draft.assistantCustomPrompt = document.getElementById("f-assistantCustomPrompt").value;
    draft.privateDnsHost = document.getElementById("f-privateDnsHost").value;
    draft.buttonRemapEnabled = document.getElementById("f-buttonRemapEnabled").checked;
    draft.trimAmazonAppsOnBoot = document.getElementById("f-trimAmazonAppsOnBoot").checked;
    draft.tailscaleRemoteAdb = document.getElementById("f-tailscaleRemoteAdb").checked;
    draft.tailscaleExitNode = document.getElementById("f-tailscaleExitNode").value;
    ["remapAlexaAction", "remapLiveTvAction", "remapApp1Action", "remapApp2Action", "remapApp3Action", "remapApp4Action"].forEach(k => {
      const sel = document.getElementById("f-" + k);
      if (sel && sel.value) draft[k] = sel.value;
    });
    patchSettings(draft);
  };

  document.getElementById("f-autoStartTailscale").onchange = (e) => {
    draft.autoStartTailscale = e.target.checked;
    patchSettings({ autoStartTailscale: draft.autoStartTailscale });
  };
  document.getElementById("f-bootToLastChannel").onchange = (e) => {
    draft.bootToLastChannel = e.target.checked;
    patchSettings({ bootToLastChannel: draft.bootToLastChannel });
  };
  document.getElementById("btnAddTravelSsid").onclick = () => {
    const inp = document.getElementById("travelSsidInput");
    const val = inp.value.trim();
    if (!val) return;
    const list = Array.isArray(draft.travelWifiPriority) ? draft.travelWifiPriority.slice() : [];
    if (!list.includes(val)) list.push(val);
    draft.travelWifiPriority = list;
    inp.value = "";
    renderTravelWifi();
    patchSettings({ travelWifiPriority: list });
  };
  document.getElementById("btnClearTravelSsids").onclick = () => {
    draft.travelWifiPriority = [];
    renderTravelWifi();
    patchSettings({ travelWifiPriority: [] });
  };

  document.getElementById("restoreFileInput").onchange = async (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    const box = document.getElementById("backupResult");
    box.innerHTML = '<div class="msg">Restoring backup…</div>';
    try {
      const text = await file.text();
      const res = await fetch("/api/restore", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: text
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      appState = data;
      draft = deepClone(data.settings || {});
      renderAll();
      box.innerHTML = '<div class="msg ok">Settings restored successfully!</div>';
      setToast("Backup restored", "ok");
    } catch (err) {
      box.innerHTML = "";
      const div = document.createElement("div");
      div.className = "msg err";
      div.textContent = "Restore failed: " + err.message;
      box.appendChild(div);
    } finally {
      e.target.value = "";
    }
  };

  // --- Multi-Tab Control Center (Settings | Remote | Channels | Network) ---
  const VALID_TABS = new Set(["settings", "remote", "channels", "network", "assistant"]);
  const initHash = (location.hash || "").replace("#", "");
  let activeTab = VALID_TABS.has(initHash) ? initHash : "settings";
  let statusPollTimer = null;
  let chFilterMode = "all";
  let chSearchTimer = null;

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
    const aiCcBtn = document.getElementById("btnRemoteAiCc");
    const ccBtn = document.getElementById("btnRemoteCc");
    if (screenEl) screenEl.textContent = (np.screen || "Home").toUpperCase() + (np.isPlaying ? " · PLAYING" : "");
    if (titleEl) titleEl.textContent = np.title || np.screen || "Ready";
    if (subEl) subEl.textContent = np.subtitle || (np.isPlaying ? "Use playback & channel buttons below" : "Tap any button below to control your TV");
    if (stopBtn) stopBtn.style.display = np.isPlaying ? "inline-flex" : "none";
    if (aiCcBtn) {
      const on = Boolean(np.aiCcEnabled);
      aiCcBtn.textContent = on ? "AI CC: ON" : "AI CC: OFF";
      aiCcBtn.className = on ? "primary" : "";
    }
    if (ccBtn) {
      const on = Boolean(np.nativeCcEnabled);
      ccBtn.textContent = on ? "CC: ON" : "CC: OFF";
      ccBtn.className = on ? "primary" : "";
    }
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

  // --- Channels Tab ---
  async function loadChannels() {
    const q = document.getElementById("chSearchInput").value.trim();
    const cat = document.getElementById("chCategorySelect").value || "all";
    const params = new URLSearchParams();
    if (q) params.set("q", q);
    if (cat && cat !== "all") params.set("category", cat);
    if (chFilterMode === "favorites") params.set("favorites", "1");
    if (chFilterMode === "catchup") params.set("catchup", "1");
    try {
      const res = await fetch("/api/channels?" + params.toString());
      if (!res.ok) return;
      const data = await res.json();
      const sel = document.getElementById("chCategorySelect");
      if (sel.options.length <= 1 && Array.isArray(data.categories)) {
        data.categories.forEach(c => {
          const opt = document.createElement("option");
          opt.value = c.id;
          opt.textContent = c.name;
          sel.appendChild(opt);
        });
      }
      document.getElementById("chCountText").textContent =
        "Showing " + (data.channels ? data.channels.length : 0) + " of " + (data.total || 0) + " channel(s)";
      const list = document.getElementById("chList");
      list.innerHTML = "";
      (data.channels || []).forEach(ch => {
        const row = document.createElement("div");
        row.className = "ch-row";
        const num = document.createElement("div");
        num.className = "ch-num";
        num.textContent = ch.number || "—";
        const main = document.createElement("div");
        main.className = "ch-main";
        const name = document.createElement("div");
        name.className = "ch-name";
        name.textContent = ch.name;
        const meta = document.createElement("div");
        meta.className = "ch-meta";
        const parts = [];
        if (ch.currentProgramTitle) parts.push(ch.currentProgramTitle);
        if (ch.remainingMinutes > 0) parts.push(ch.remainingMinutes + "m left");
        if (parts.length === 0 && ch.categoryName) parts.push(ch.categoryName);
        meta.textContent = parts.join(" · ") || "Live";
        main.appendChild(name);
        main.appendChild(meta);

        const acts = document.createElement("div");
        acts.className = "ch-actions";
        const watchBtn = document.createElement("button");
        watchBtn.type = "button";
        watchBtn.className = "primary small";
        watchBtn.textContent = "Watch";
        watchBtn.onclick = () => tuneChannel(ch.streamId, "live");
        acts.appendChild(watchBtn);

        if (ch.hasCatchUp) {
          const cuBtn = document.createElement("button");
          cuBtn.type = "button";
          cuBtn.className = "small";
          cuBtn.textContent = "↺";
          cuBtn.title = "Restart Show";
          cuBtn.onclick = () => tuneChannel(ch.streamId, "restart");
          acts.appendChild(cuBtn);
        }

        const favBtn = document.createElement("button");
        favBtn.type = "button";
        favBtn.className = "small";
        favBtn.textContent = ch.isFavorite ? "★" : "☆";
        favBtn.title = "Toggle Favorite";
        favBtn.onclick = async () => { await tuneChannel(ch.streamId, "favorite"); loadChannels(); };
        acts.appendChild(favBtn);

        row.appendChild(num);
        row.appendChild(main);
        row.appendChild(acts);
        list.appendChild(row);
      });
    } catch (_) {}
  }

  async function tuneChannel(streamId, action) {
    try {
      const res = await fetch("/api/channels/tune", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ streamId, action })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.nowPlaying) renderNowPlaying(data.nowPlaying);
      setToast("Channel command sent: " + action, "ok");
    } catch (err) {
      setToast("Error: " + err.message, "err");
    }
  }

  // --- Network Tab ---
  function renderWifiPanel(wifi) {
    if (!wifi) return;
    const st = wifi.status || {};
    const statusBox = document.getElementById("netWifiStatus");
    statusBox.innerHTML = "";
    const left = document.createElement("div");
    const t = document.createElement("div");
    t.className = "list-title";
    t.textContent = st.isConnected
      ? ("Connected to " + (st.connectedSsid || "Wi-Fi"))
      : (st.isWifiEnabled ? "Not connected" : "Wi-Fi turned off");
    const m = document.createElement("div");
    m.className = "list-meta";
    const parts = [];
    if (st.ipAddress) parts.push(st.ipAddress);
    if (st.frequencyMhz >= 5000) parts.push("5 GHz");
    else if (st.frequencyMhz >= 2400) parts.push("2.4 GHz");
    if (st.linkSpeedMbps > 0) parts.push(st.linkSpeedMbps + " Mbps");
    if (wifi.hasRootWifiControl) parts.push("Root Control Active");
    m.textContent = parts.join(" · ") || "Ready";
    left.appendChild(t);
    left.appendChild(m);
    const dot = document.createElement("span");
    dot.className = "dot" + (st.isConnected ? " on" : " err");
    statusBox.appendChild(left);
    statusBox.appendChild(dot);

    const portalEl = document.getElementById("portalAlert");
    if (st.captivePortalDetected) {
      portalEl.style.display = "block";
      document.getElementById("portalAlertUrl").textContent = st.captivePortalUrl || "Captive portal detected";
    } else {
      portalEl.style.display = "none";
    }

    const savedWrap = document.getElementById("netSavedWrap");
    const savedList = document.getElementById("netSavedList");
    const saved = wifi.savedNetworks || [];
    if (saved.length > 0) {
      savedWrap.style.display = "block";
      savedList.innerHTML = "";
      saved.forEach(n => {
        const isConn = st.isConnected && n.ssid === st.connectedSsid;
        const item = document.createElement("div");
        item.className = "list-item";
        const l = document.createElement("div");
        l.innerHTML = "";
        const nt = document.createElement("div");
        nt.className = "list-title";
        nt.textContent = n.ssid;
        const nm = document.createElement("div");
        nm.className = "list-meta";
        nm.textContent = (isConn ? "CONNECTED · " : "Saved · ") + n.security;
        l.appendChild(nt);
        l.appendChild(nm);
        const ctrls = document.createElement("div");
        ctrls.style.display = "flex";
        ctrls.style.gap = "6px";
        if (!isConn) {
          const sw = document.createElement("button");
          sw.type = "button";
          sw.className = "small";
          sw.textContent = "Select";
          sw.onclick = () => {
            document.getElementById("netSsidInput").value = n.ssid;
            document.getElementById("netSecuritySelect").value = n.security;
          };
          ctrls.appendChild(sw);
        }
        const fg = document.createElement("button");
        fg.type = "button";
        fg.className = "small danger";
        fg.textContent = "Forget";
        fg.onclick = () => wifiAction({ action: "forget", networkId: n.networkId });
        ctrls.appendChild(fg);
        item.appendChild(l);
        item.appendChild(ctrls);
        savedList.appendChild(item);
      });
    } else {
      savedWrap.style.display = "none";
    }

    const scannedWrap = document.getElementById("netScannedWrap");
    const scannedList = document.getElementById("netScannedList");
    const scanned = wifi.scannedNetworks || [];
    if (scanned.length > 0) {
      scannedWrap.style.display = "block";
      scannedList.innerHTML = "";
      scanned.forEach(n => {
        const item = document.createElement("div");
        item.className = "list-item";
        const l = document.createElement("div");
        const nt = document.createElement("div");
        nt.className = "list-title";
        nt.textContent = n.ssid;
        const nm = document.createElement("div");
        nm.className = "list-meta";
        nm.textContent = (n.frequencyMhz >= 5000 ? "5 GHz" : "2.4 GHz") + " · " + n.security + " · " + (n.signalBars || 0) + "/4 bars" + (n.isConnected ? " · Connected" : (n.isSaved ? " · Saved" : ""));
        l.appendChild(nt);
        l.appendChild(nm);
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "small";
        btn.textContent = "Use";
        btn.onclick = () => {
          document.getElementById("netSsidInput").value = n.ssid;
          document.getElementById("netSecuritySelect").value = n.security;
        };
        item.appendChild(l);
        item.appendChild(btn);
        scannedList.appendChild(item);
      });
    } else {
      scannedWrap.style.display = "none";
    }

    // Mirror Tailscale status inside Network tab
    const ts = appState.tailscale || {};
    const tsBox = document.getElementById("netTsBox");
    tsBox.innerHTML = "";
    const tl = document.createElement("div");
    const tt = document.createElement("div");
    tt.className = "list-title";
    tt.textContent = "Tailscale: " + (ts.statusLabel || ts.status || "Unknown");
    const tm = document.createElement("div");
    tm.className = "list-meta";
    tm.textContent = [ts.selfIp ? ("IP " + ts.selfIp) : "", ts.tailnetName || "", ts.errorMessage || ""].filter(Boolean).join(" · ") || "Not connected";
    tl.appendChild(tt);
    tl.appendChild(tm);
    const tdot = document.createElement("span");
    tdot.className = "dot" + (ts.isConnected ? " on" : (ts.status === "ERROR" ? " err" : ""));
    tsBox.appendChild(tl);
    tsBox.appendChild(tdot);
  }

  function renderDiagnostics(report) {
    if (!report) return;
    document.getElementById("diagSummary").textContent = report.summary || "";
    const box = document.getElementById("diagSteps");
    box.innerHTML = "";
    (report.steps || []).forEach(step => {
      const item = document.createElement("div");
      item.className = "list-item";
      const l = document.createElement("div");
      const t = document.createElement("div");
      t.className = "list-title";
      t.textContent = step.name + (step.latencyMs ? (" (" + step.latencyMs + "ms)") : "");
      const m = document.createElement("div");
      m.className = "list-meta";
      m.textContent = step.detail || "";
      l.appendChild(t);
      l.appendChild(m);
      const pill = document.createElement("span");
      pill.className = "diag-pill " + step.status;
      pill.textContent = step.status;
      item.appendChild(l);
      item.appendChild(pill);
      box.appendChild(item);
    });
  }

  async function refreshWifiPanel() {
    try {
      const res = await fetch("/api/wifi");
      if (!res.ok) return;
      const wifi = await res.json();
      appState.wifi = wifi;
      renderWifiPanel(wifi);
    } catch (_) {}
  }

  async function wifiAction(payload) {
    const msgBox = document.getElementById("netWifiMsg");
    msgBox.innerHTML = '<div class="msg">Working…</div>';
    try {
      const res = await fetch("/api/wifi", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.wifi) {
        appState.wifi = data.wifi;
        renderWifiPanel(data.wifi);
      }
      msgBox.innerHTML = "";
      const div = document.createElement("div");
      div.className = "msg ok";
      div.textContent = data.message || "Done";
      msgBox.appendChild(div);
    } catch (err) {
      msgBox.innerHTML = "";
      const div = document.createElement("div");
      div.className = "msg err";
      div.textContent = err.message;
      msgBox.appendChild(div);
    }
  }

  function renderRemapSelect(elId, key) {
    const sel = document.getElementById(elId);
    if (!sel) return;
    const desc = descriptorFor(key);
    sel.innerHTML = "";
    (desc.options || []).forEach(opt => {
      const o = document.createElement("option");
      o.value = opt.value;
      o.textContent = opt.label;
      if (draft[key] === opt.value) o.selected = true;
      sel.appendChild(o);
    });
    sel.onchange = () => {
      draft[key] = sel.value;
      patchSettings({ [key]: sel.value });
    };
  }

  let autoScreenTimer = null;
  let lastWifiCreds = null;

  function refreshTvScreen() {
    const img = document.getElementById("tvScreenImg");
    const msg = document.getElementById("tvScreenMsg");
    if (!img || !msg) return;
    msg.textContent = "Capturing…";
    const nextUrl = "/api/root/screenshot?t=" + Date.now();
    const loader = new Image();
    loader.onload = () => {
      img.src = nextUrl;
      img.style.display = "block";
      msg.style.display = "none";
    };
    loader.onerror = () => {
      msg.style.display = "block";
      msg.textContent = "Screenshot unavailable (requires root).";
    };
    loader.src = nextUrl;
  }

  function renderRootHealth(h) {
    if (!h) return;
    const titleEl = document.getElementById("rootHealthTitle");
    const metaEl = document.getElementById("rootHealthMeta");
    const macEl = document.getElementById("netMacSummary");
    const dnsInp = document.getElementById("netDnsInput");
    const remapEl = document.getElementById("rootRemapStatus");
    const tempStr = h.socTempC != null ? (h.socTempC.toFixed(1) + "°C") : "—";
    if (titleEl) {
      titleEl.textContent = (h.hasRoot ? "Root Active" : "Root Unavailable") + " · SoC " + tempStr + " · Swappiness " + h.swappiness;
    }
    if (metaEl) {
      const mins = Math.floor((h.uptimeSec || 0) / 60);
      const hrs = Math.floor(mins / 60);
      const upStr = hrs > 0 ? (hrs + "h " + (mins % 60) + "m") : (mins + "m");
      metaEl.textContent = "RAM " + h.memUsedMb + "/" + h.memTotalMb + " MB (free " + h.memAvailableMb + " MB) · ZRAM " + h.zramUsedMb + "/" + h.zramTotalMb + " MB (" + (h.zramCompressedMb || 0) + " MB compressed, " + (h.zramAlgorithm || "—") + ") · Up " + upStr;
    }
    if (macEl) {
      macEl.textContent = "Current: " + (h.wifiMacCurrent || "—") + " · Factory: " + (h.wifiMacFactory || "—");
    }
    if (dnsInp && !dnsInp.value) {
      dnsInp.value = h.privateDnsMode === "hostname" ? (h.privateDnsSpecifier || "") : (h.privateDnsMode === "opportunistic" ? "auto" : "");
    }
    if (remapEl) {
      remapEl.textContent = h.remapperRunning
        ? ("Listening on " + (h.remapperDevice || "input") + (h.lastCapturedKey ? (" · Last key: " + h.lastCapturedKey) : ""))
        : ("Remapper inactive" + (h.lastCapturedKey ? (" · Last key: " + h.lastCapturedKey) : ""));
    }
  }

  async function refreshRootHealth() {
    try {
      const res = await fetch("/api/root/health");
      if (!res.ok) return;
      const h = await res.json();
      renderRootHealth(h);
    } catch (_) {}
  }

  async function applyRootDns(host, msgElId) {
    const box = document.getElementById(msgElId);
    if (box) box.innerHTML = '<div class="msg">Applying DNS…</div>';
    try {
      const res = await fetch("/api/root/dns", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ hostname: host })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.health) renderRootHealth(data.health);
      draft.privateDnsHost = data.hostname || "";
      document.getElementById("f-privateDnsHost").value = draft.privateDnsHost;
      if (box) box.innerHTML = '<div class="msg ok">' + (data.message || "DNS updated") + '</div>';
    } catch (err) {
      if (box) {
        box.innerHTML = "";
        const d = document.createElement("div");
        d.className = "msg err";
        d.textContent = err.message;
        box.appendChild(d);
      }
    }
  }

  function showRootMsg(elId, text, ok) {
    const box = document.getElementById(elId);
    if (!box) return;
    box.innerHTML = "";
    const d = document.createElement("div");
    d.className = "msg " + (ok ? "ok" : "err");
    d.textContent = text;
    box.appendChild(d);
  }

  function switchTab(tab) {
    activeTab = VALID_TABS.has(tab) ? tab : "settings";
    ["settings", "remote", "channels", "network", "assistant"].forEach(name => {
      const panel = document.getElementById("panel-" + name);
      const btn = document.getElementById("tabBtn" + name.charAt(0).toUpperCase() + name.slice(1));
      if (panel) panel.style.display = (activeTab === name) ? "block" : "none";
      if (btn) btn.className = "tab-btn" + (activeTab === name ? " active" : "");
    });
    document.getElementById("saveBar").style.display = (activeTab === "settings") ? "block" : "none";
    if (location.hash !== "#" + activeTab) history.replaceState(null, "", "#" + activeTab);
    if (statusPollTimer) { clearInterval(statusPollTimer); statusPollTimer = null; }
    if (activeTab !== "remote" && autoScreenTimer) {
      clearInterval(autoScreenTimer);
      autoScreenTimer = null;
      const chk = document.getElementById("chkAutoScreen");
      if (chk) chk.checked = false;
    }
    if (activeTab === "settings") {
      refreshRootHealth();
      refreshAmazonBloat();
    } else if (activeTab === "remote") {
      pollRemoteStatus();
      refreshAssistantPanel();
      refreshRoutines();
      refreshAutomations();
      refreshWebhooks();
      refreshSoul();
      statusPollTimer = setInterval(pollRemoteStatus, 2500);
    } else if (activeTab === "channels") {
      loadChannels();
    } else if (activeTab === "network") {
      refreshWifiPanel();
      refreshRootHealth();
      refreshTailscalePower();
      if (appState.diagnostics) renderDiagnostics(appState.diagnostics);
    } else if (activeTab === "assistant") {
      refreshAssistantPanel();
      refreshHarnessPanel();
      statusPollTimer = setInterval(refreshAssistantPanel, 4000);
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

  async function refreshRoutines() {
    const host = document.getElementById("routinesList");
    if (!host) return;
    try {
      const res = await fetch("/api/harness/routines");
      if (!res.ok) return;
      const data = await res.json();
      host.innerHTML = "";
      (data.routines || []).forEach(r => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "small";
        btn.textContent = r.name;
        btn.title = r.description || "";
        btn.onclick = async () => {
          try {
            const rr = await fetch("/api/harness/routines/run", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ routine: r.id })
            });
            const d = await rr.json();
            setRemoteToast(d.message || ("Ran " + r.name), d.ok ? "ok" : "err");
          } catch (err) {
            setRemoteToast("Error: " + err.message, "err");
          }
        };
        host.appendChild(btn);
      });
    } catch (_e) {}
  }

  async function refreshAutomations() {
    const host = document.getElementById("automationsList");
    if (!host) return;
    try {
      const res = await fetch("/api/harness/automations");
      if (!res.ok) return;
      const data = await res.json();
      const rules = data.automations || [];
      host.innerHTML = rules.length ? "" : '<p class="hint" style="margin:0">No watch automations configured yet.</p>';
      rules.forEach(r => {
        const row = document.createElement("div");
        row.style.cssText = "display:flex;justify-content:space-between;align-items:center;gap:8px;padding:8px 10px;border:1px solid rgba(255,255,255,0.1);border-radius:10px;flex-wrap:wrap";
        const trig = r.triggerType === "cron" ? ("cron " + r.cronExpr)
          : r.triggerType === "heartbeat" ? ("every " + r.intervalMinutes + "m")
          : r.triggerType;
        const meta = document.createElement("div");
        meta.style.cssText = "font-size:12px;line-height:1.35";
        meta.innerHTML = "<strong>" + esc(r.name) + "</strong> · <span>" + esc(trig) + " → " + esc(r.actionType) + (r.actionArg ? " (" + esc(r.actionArg) + ")" : "") + "</span>"
          + (r.lastResult ? '<div style="opacity:.7">Last: ' + esc(r.lastResult) + '</div>' : "");
        const btns = document.createElement("div");
        btns.className = "btn-row";
        const tog = document.createElement("button");
        tog.type = "button";
        tog.className = "small";
        tog.textContent = r.enabled ? "Disable" : "Enable";
        tog.onclick = async () => {
          await fetch("/api/harness/automations/toggle", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: r.id, enabled: !r.enabled })
          });
          refreshAutomations();
        };
        const runBtn = document.createElement("button");
        runBtn.type = "button";
        runBtn.className = "small";
        runBtn.textContent = "Run";
        runBtn.onclick = async () => {
          const rr = await fetch("/api/harness/automations/run", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: r.id })
          });
          const d = await rr.json();
          setRemoteToast(d.message || d.error || "Done", rr.ok ? "ok" : "err");
          refreshAutomations();
        };
        const del = document.createElement("button");
        del.type = "button";
        del.className = "small";
        del.textContent = "Del";
        del.onclick = async () => {
          await fetch("/api/harness/automations/delete", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: r.id })
          });
          refreshAutomations();
        };
        btns.append(tog, runBtn, del);
        row.append(meta, btns);
        host.appendChild(row);
      });
    } catch (_e) {}
  }

  async function refreshWebhooks() {
    const host = document.getElementById("webhooksList");
    if (!host) return;
    try {
      const res = await fetch("/api/harness/webhooks");
      if (!res.ok) return;
      const data = await res.json();
      const hooks = data.webhooks || [];
      host.innerHTML = hooks.length ? "" : '<p class="hint" style="margin:0">No smart-home webhooks saved yet.</p>';
      hooks.forEach(wh => {
        const row = document.createElement("div");
        row.style.cssText = "display:flex;justify-content:space-between;align-items:center;gap:8px;padding:8px 10px;border:1px solid rgba(255,255,255,0.1);border-radius:10px;flex-wrap:wrap";
        const meta = document.createElement("div");
        meta.style.cssText = "font-size:12px;line-height:1.35";
        meta.innerHTML = "<strong>" + esc(wh.name) + "</strong> · <span>" + esc(wh.method) + " " + esc(wh.url) + "</span>";
        const btns = document.createElement("div");
        btns.className = "btn-row";
        const testBtn = document.createElement("button");
        testBtn.type = "button";
        testBtn.className = "small";
        testBtn.textContent = "Test";
        testBtn.onclick = async () => {
          const rr = await fetch("/api/harness/webhooks/run", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: wh.id, payload: "test" })
          });
          const d = await rr.json();
          setRemoteToast(d.message || "Tested webhook", d.ok ? "ok" : "err");
        };
        const del = document.createElement("button");
        del.type = "button";
        del.className = "small";
        del.textContent = "Del";
        del.onclick = async () => {
          await fetch("/api/harness/webhooks/delete", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: wh.id })
          });
          refreshWebhooks();
        };
        btns.append(testBtn, del);
        row.append(meta, btns);
        host.appendChild(row);
      });
    } catch (_e) {}
  }

  function esc(s) {
    return String(s || "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
  }

  function updateSoulStats(text) {
    const el = document.getElementById("soulStats");
    if (!el) return;
    const len = (text || "").length;
    el.textContent = len + " chars · ~" + Math.ceil(len / 4) + " tokens";
  }

  function renderSoulTeams(teams) {
    const host = document.getElementById("soulTeamsBadges");
    if (!host) return;
    host.innerHTML = "";
    (teams || []).forEach(t => {
      const span = document.createElement("span");
      span.style.cssText = "font-size:11px;padding:3px 8px;border-radius:999px;background:rgba(232,56,155,0.18);border:1px solid rgba(232,56,155,0.4)";
      span.textContent = "★ " + t;
      host.appendChild(span);
    });
  }

  async function refreshSoul() {
    const ta = document.getElementById("soulMarkdown");
    if (!ta) return;
    try {
      const res = await fetch("/api/harness/soul");
      if (!res.ok) return;
      const d = await res.json();
      ta.value = d.markdown || "";
      updateSoulStats(ta.value);
      renderSoulTeams((d.parsed && d.parsed.favoriteTeams) || []);
    } catch (_e) {}
  }

  const soulTa = document.getElementById("soulMarkdown");
  if (soulTa) soulTa.addEventListener("input", () => updateSoulStats(soulTa.value));
  const btnSaveSoul = document.getElementById("btnSaveSoul");
  if (btnSaveSoul) btnSaveSoul.onclick = async () => {
    const md = document.getElementById("soulMarkdown").value;
    const res = await fetch("/api/harness/soul", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ markdown: md })
    });
    const d = await res.json();
    if (res.ok) {
      updateSoulStats(d.markdown || md);
      renderSoulTeams(d.favoriteTeams || []);
      setRemoteToast("Saved SOUL.md", "ok");
    } else {
      setRemoteToast(d.error || "Failed to save SOUL.md", "err");
    }
  };
  const btnResetSoul = document.getElementById("btnResetSoul");
  if (btnResetSoul) btnResetSoul.onclick = async () => {
    const res = await fetch("/api/harness/soul", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ reset: true })
    });
    const d = await res.json();
    if (res.ok) {
      document.getElementById("soulMarkdown").value = d.markdown || "";
      updateSoulStats(d.markdown || "");
      renderSoulTeams([]);
      setRemoteToast("Reset SOUL.md to template", "ok");
    }
  };

  const btnAddAuto = document.getElementById("btnAddAutomation");
  if (btnAddAuto) btnAddAuto.onclick = async () => {
    const triggerType = document.getElementById("autoTrigger").value;
    const sched = document.getElementById("autoSchedule").value.trim();
    const payload = {
      name: document.getElementById("autoName").value.trim(),
      triggerType,
      cronExpr: triggerType === "cron" ? sched : "",
      intervalMinutes: triggerType === "heartbeat" ? (parseInt(sched, 10) || 30) : 30,
      teamOrLeague: document.getElementById("autoTeam").value.trim(),
      actionType: document.getElementById("autoAction").value,
      actionArg: document.getElementById("autoActionArg").value.trim(),
      oneShot: document.getElementById("autoOneShot").checked
    };
    const res = await fetch("/api/harness/automations", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload)
    });
    const d = await res.json();
    setRemoteToast(res.ok ? ("Saved " + d.name) : (d.error || "Save failed"), res.ok ? "ok" : "err");
    if (res.ok) {
      document.getElementById("autoName").value = "";
      refreshAutomations();
    }
  };

  const btnAddWh = document.getElementById("btnAddWebhook");
  if (btnAddWh) btnAddWh.onclick = async () => {
    const payload = {
      name: document.getElementById("whName").value.trim(),
      method: document.getElementById("whMethod").value,
      url: document.getElementById("whUrl").value.trim(),
      bodyTemplate: document.getElementById("whBody").value.trim()
    };
    const res = await fetch("/api/harness/webhooks", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload)
    });
    const d = await res.json();
    setRemoteToast(res.ok ? ("Saved " + d.name) : (d.error || "Save failed"), res.ok ? "ok" : "err");
    if (res.ok) {
      document.getElementById("whName").value = "";
      document.getElementById("whUrl").value = "";
      document.getElementById("whBody").value = "";
      refreshWebhooks();
    }
  };

  document.getElementById("tabBtnSettings").onclick = () => switchTab("settings");
  document.getElementById("tabBtnRemote").onclick = () => switchTab("remote");
  document.getElementById("tabBtnChannels").onclick = () => switchTab("channels");
  document.getElementById("tabBtnNetwork").onclick = () => switchTab("network");
  document.getElementById("tabBtnAssistant").onclick = () => switchTab("assistant");

  document.getElementById("btnToggleAsstKey").onclick = () => {
    const el = document.getElementById("f-assistantApiKey");
    const btn = document.getElementById("btnToggleAsstKey");
    if (el.type === "password") { el.type = "text"; btn.textContent = "Hide"; }
    else { el.type = "password"; btn.textContent = "Show"; }
  };

  document.getElementById("btnSaveAssistant").onclick = () => {
    patchSettings({
      assistantBaseUrl: document.getElementById("f-assistantBaseUrl").value,
      assistantApiKey: document.getElementById("f-assistantApiKey").value,
      assistantChatModel: document.getElementById("f-assistantChatModel").value,
      assistantSttModel: document.getElementById("f-assistantSttModel").value,
      assistantTtsModel: document.getElementById("f-assistantTtsModel").value,
      assistantTtsVoice: document.getElementById("f-assistantTtsVoice").value,
      assistantVisionModel: document.getElementById("f-assistantVisionModel").value,
      assistantLocalModelUrl: document.getElementById("f-assistantLocalModelUrl").value
    });
  };

  const LFM25_VL_URL = "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_K_M.gguf";
  const LFM25_VL_MMPROJ_URL = "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/mmproj-LFM2.5-VL-450m-Q8_0.gguf";
  const LFM25_URL = "https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/resolve/main/LFM2.5-350M-Q4_K_M.gguf";
  const LFM350_URL = "https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_K_M.gguf";
  const LFM700_URL = "https://huggingface.co/LiquidAI/LFM2-700M-GGUF/resolve/main/LFM2-700M-Q4_K_M.gguf";

  function renderLocalLlmStatus(llm) {
    const el = document.getElementById("localLlmStatus");
    if (!el || !llm) return;
    if (llm.status === "READY") {
      const mb = Math.max(1, Math.round((llm.totalBytes || 0) / (1024 * 1024)));
      const runTag = llm.serverRunning ? " · Running" : " · Idle";
      const visTag = llm.hasMmproj ? " · Vision ✓" : "";
      el.textContent = (llm.fileName || "GGUF") + " (" + mb + " MB" + visTag + runTag + ")";
    } else if (llm.status === "DOWNLOADING") {
      el.textContent = (llm.stage || "Downloading…") + " " + (llm.progressPercent || 0) + "%";
    } else if (llm.status === "ERROR") {
      el.textContent = "Error: " + (llm.message || "failed");
    } else {
      el.textContent = "No GGUF downloaded";
    }
  }

  document.getElementById("btnUseLocalLlm").onclick = async () => {
    document.getElementById("f-assistantChatModel").value = "on-device";
    await patchSettings({ assistantChatModel: "on-device" });
    setToast("Using on-device LFM2.5 chat model", "ok");
  };

  document.getElementById("btnPresetLfm25Vl").onclick = async () => {
    document.getElementById("f-assistantLocalModelUrl").value = LFM25_VL_URL;
    await patchSettings({ assistantLocalModelUrl: LFM25_VL_URL });
    setToast("Selected LFM2.5-VL-450M (+ mmproj auto-download)", "ok");
  };

  document.getElementById("btnPresetLfm25").onclick = async () => {
    document.getElementById("f-assistantLocalModelUrl").value = LFM25_URL;
    await patchSettings({ assistantLocalModelUrl: LFM25_URL });
  };

  document.getElementById("btnPresetLfm350").onclick = async () => {
    document.getElementById("f-assistantLocalModelUrl").value = LFM350_URL;
    await patchSettings({ assistantLocalModelUrl: LFM350_URL });
  };

  document.getElementById("btnPresetLfm700").onclick = async () => {
    document.getElementById("f-assistantLocalModelUrl").value = LFM700_URL;
    await patchSettings({ assistantLocalModelUrl: LFM700_URL });
  };

  const btnDlMmproj = document.getElementById("btnDownloadMmproj");
  if (btnDlMmproj) btnDlMmproj.onclick = async () => {
    const url = prompt("mmproj GGUF URL:", LFM25_VL_MMPROJ_URL);
    if (!url) return;
    setToast("Downloading mmproj vision projector…", "ok");
    const res = await fetch("/api/assistant/local-llm/mmproj-download", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ url: url.trim() })
    });
    const d = await res.json();
    if (d.localLlm) renderLocalLlmStatus(d.localLlm);
    setToast(res.ok ? "Vision projector ready" : (d.error || "mmproj failed"), res.ok ? "ok" : "err");
  };

  document.getElementById("btnDownloadLocalLlm").onclick = async () => {
    const url = document.getElementById("f-assistantLocalModelUrl").value.trim();
    await patchSettings({ assistantLocalModelUrl: url });
    const el = document.getElementById("localLlmStatus");
    if (el) el.textContent = "Starting GGUF download…";
    try {
      const res = await fetch("/api/assistant/llm/download", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ url })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      renderLocalLlmStatus(data.localLlm);
      setToast("Local LLM GGUF ready!", "ok");
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
      setToast("GGUF download error: " + err.message, "err");
    }
  };

  document.getElementById("btnTestLocalLlm").onclick = async () => {
    const btn = document.getElementById("btnTestLocalLlm");
    if (btn && btn.disabled) return;
    const el = document.getElementById("localLlmStatus");
    if (btn) btn.disabled = true;
    if (el) el.textContent = "Testing LFM2 on TV…";
    try {
      const res = await fetch("/api/assistant/llm/test", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      const detail = (data.toolCalls && data.toolCalls.length) ? data.toolCalls.join(", ") : (data.reply || "OK");
      if (el) el.textContent = "OK in " + data.durationMs + "ms: " + detail;
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
    } finally {
      if (btn) btn.disabled = false;
    }
  };

  document.getElementById("btnStopLocalLlm").onclick = async () => {
    const res = await fetch("/api/assistant/llm/stop", { method: "POST" });
    const data = await res.json();
    if (data.localLlm) renderLocalLlmStatus(data.localLlm);
    setToast("Unloaded local LLM from RAM", "ok");
  };

  document.getElementById("btnDeleteLocalLlm").onclick = async () => {
    const res = await fetch("/api/assistant/llm/delete", { method: "POST" });
    const data = await res.json();
    if (data.localLlm) renderLocalLlmStatus(data.localLlm);
    setToast("Deleted local LLM GGUF", "ok");
  };

  function renderLocalTtsStatus(tts) {
    const el = document.getElementById("localTtsStatus");
    if (!el || !tts) return;
    if (tts.status === "READY") {
      const mb = Math.max(1, Math.round((tts.totalBytes || 0) / (1024 * 1024)));
      el.textContent = "Piper Ready (" + mb + " MB)";
    } else if (tts.status === "DOWNLOADING") {
      el.textContent = (tts.stage || "Downloading…") + " " + (tts.progressPercent || 0) + "%";
    } else if (tts.status === "ERROR") {
      el.textContent = "Error: " + (tts.message || "failed");
    } else {
      el.textContent = "Piper not downloaded";
    }
  }

  document.getElementById("btnUseLocalTts").onclick = async () => {
    document.getElementById("f-assistantTtsModel").value = "on-device";
    await patchSettings({ assistantTtsModel: "on-device" });
    const el = document.getElementById("localTtsStatus");
    if (el) el.textContent = "Downloading Piper (~20 MB)…";
    try {
      const res = await fetch("/api/assistant/tts/download", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      renderLocalTtsStatus(data.localTts);
      setToast("On-device Piper TTS ready!", "ok");
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
      setToast("Piper download error: " + err.message, "err");
    }
  };

  document.getElementById("btnUseLocalStt").onclick = async () => {
    document.getElementById("f-assistantSttModel").value = "on-device";
    await patchSettings({ assistantSttModel: "on-device" });
    setToast("Using on-device AI CC model for STT", "ok");
  };

  document.getElementById("btnUseSystemTts").onclick = async () => {
    document.getElementById("f-assistantTtsModel").value = "system";
    await patchSettings({ assistantTtsModel: "system" });
    setToast("Using Android system TTS", "ok");
  };

  document.getElementById("btnUseSystemStt").onclick = async () => {
    document.getElementById("f-assistantSttModel").value = "system";
    await patchSettings({ assistantSttModel: "system" });
    setToast("Using Android system STT (TV mic)", "ok");
  };

  document.getElementById("btnTestSystemTts").onclick = async () => {
    const el = document.getElementById("localTtsStatus");
    if (el) el.textContent = "Synthesizing system voice…";
    try {
      const res = await fetch("/api/assistant/tts/test", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ engine: "system" })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (el) {
        el.textContent = data.bytes > 0
          ? "System spoke in " + data.durationMs + "ms (" + Math.round(data.bytes / 1024) + " KB)"
          : "System spoke directly in " + data.durationMs + "ms";
      }
    } catch (err) {
      if (el) el.textContent = "System TTS error: " + err.message;
    }
  };

  document.getElementById("btnTestLocalTts").onclick = async () => {
    const el = document.getElementById("localTtsStatus");
    if (el) el.textContent = "Synthesizing on TV…";
    try {
      const res = await fetch("/api/assistant/tts/test", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (el) el.textContent = "Spoke in " + data.durationMs + "ms (" + Math.round(data.bytes / 1024) + " KB)";
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
    }
  };

  document.getElementById("btnDeleteLocalTts").onclick = async () => {
    const res = await fetch("/api/assistant/tts/delete", { method: "POST" });
    const data = await res.json();
    if (data.localTts) renderLocalTtsStatus(data.localTts);
    setToast("Deleted Piper TTS model", "ok");
  };

  document.getElementById("btnFetchAsstModels").onclick = async () => {
    const msg = document.getElementById("asstSettingsMsg");
    const chips = document.getElementById("asstModelChips");
    msg.innerHTML = '<div class="msg">Fetching models…</div>';
    chips.innerHTML = "";
    try {
      await patchSettings({
        assistantBaseUrl: document.getElementById("f-assistantBaseUrl").value,
        assistantApiKey: document.getElementById("f-assistantApiKey").value
      });
      const res = await fetch("/api/assistant/models");
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      const models = data.models || [];
      msg.innerHTML = '<div class="msg ok">Loaded ' + models.length + ' model(s). Tap to assign:</div>';
      models.slice(0, 24).forEach(m => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "chip";
        b.textContent = m;
        b.onclick = () => {
          const lower = m.toLowerCase();
          if (lower.includes("whisper") || lower.includes("stt") || lower.includes("transcrib")) {
            document.getElementById("f-assistantSttModel").value = m;
          } else if (lower.includes("tts") || lower.includes("speech") || lower.includes("kokoro")) {
            document.getElementById("f-assistantTtsModel").value = m;
          } else {
            document.getElementById("f-assistantChatModel").value = m;
          }
          setToast("Assigned " + m + " — tap Save Assistant", "ok");
        };
        chips.appendChild(b);
      });
    } catch (err) {
      msg.innerHTML = "";
      const d = document.createElement("div");
      d.className = "msg err";
      d.textContent = err.message;
      msg.appendChild(d);
    }
  };

  let mediaRec = null;
  let mediaChunks = [];
  let cachedChatHistory = [];
  let pendingUserBubble = null;
  let lastAudioByIndex = {};

  function formatChatTime(ms) {
    if (!ms) return "";
    try {
      return new Date(ms).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
    } catch (_) {
      return "";
    }
  }

  function updateAssistantModelSummary() {
    const el = document.getElementById("asstModelSummary");
    if (!el) return;
    const chat = draft.assistantChatModel || "default";
    const stt = draft.assistantSttModel || "off";
    const tts = draft.assistantTtsModel || "off";
    el.textContent = "Chat: " + chat + " · STT: " + stt + " · TTS: " + tts;
  }

  function renderChatContainer(container, history, compact) {
    if (!container) return;
    container.innerHTML = "";
    const items = (history || []).slice();
    if (pendingUserBubble) {
      items.push({ role: "user", text: pendingUserBubble.text, timestampMs: pendingUserBubble.timestampMs, actions: [] });
      items.push({ role: "assistant", text: pendingUserBubble.error || "Thinking…", timestampMs: Date.now(), actions: [], thinking: !pendingUserBubble.error, error: Boolean(pendingUserBubble.error) });
    }
    const visible = compact ? items.slice(-4) : items;
    if (!visible.length) {
      const empty = document.createElement("div");
      empty.className = "chat-empty";
      empty.textContent = compact
        ? "Try: “Switch to CNN” or “What's on ESPN tonight?”"
        : "Start a conversation — change channels, check the TV guide, or schedule a show reminder.";
      container.appendChild(empty);
      return;
    }
    const offset = items.length - visible.length;
    visible.forEach((t, i) => {
      const absIdx = offset + i;
      const isUser = t.role === "user";
      const row = document.createElement("div");
      row.className = "chat-row " + (isUser ? "user" : "assistant");

      const bubble = document.createElement("div");
      bubble.className = "chat-bubble" + (t.thinking ? " thinking" : "") + (t.error ? " error" : "");
      bubble.textContent = t.text || "";
      row.appendChild(bubble);

      if (!isUser && Array.isArray(t.actions) && t.actions.length > 0) {
        const acts = document.createElement("div");
        acts.className = "chat-actions";
        t.actions.forEach(a => {
          const pill = document.createElement("span");
          pill.className = "chat-action-pill";
          pill.textContent = "✓ " + (a.summary || a.tool || "Done");
          acts.appendChild(pill);
        });
        row.appendChild(acts);
      }

      if (!isUser && lastAudioByIndex[absIdx]) {
        const playBtn = document.createElement("button");
        playBtn.type = "button";
        playBtn.className = "small chat-play-btn";
        playBtn.textContent = "▶ Play";
        const audioInfo = lastAudioByIndex[absIdx];
        playBtn.onclick = () => {
          const a = new Audio("data:" + audioInfo.mime + ";base64," + audioInfo.b64);
          a.play().catch(() => {});
        };
        row.appendChild(playBtn);
      }

      if (!compact) {
        const meta = document.createElement("div");
        meta.className = "chat-meta";
        const roleLabel = isUser ? "You" : "Assistant";
        const ts = formatChatTime(t.timestampMs);
        meta.textContent = ts ? (roleLabel + " · " + ts) : roleLabel;
        row.appendChild(meta);
      }
      container.appendChild(row);
    });
    container.scrollTop = container.scrollHeight;
  }

  function renderAssistantHistory(history) {
    cachedChatHistory = Array.isArray(history) ? history : [];
    renderChatContainer(document.getElementById("asstChatLog"), cachedChatHistory, false);
    renderChatContainer(document.getElementById("remoteChatLog"), cachedChatHistory, true);
  }

  function renderRemindersList(list) {
    const box = document.getElementById("asstRemindersList");
    if (!box) return;
    box.innerHTML = "";
    if (!list || !list.length) {
      box.innerHTML = '<div class="list-meta">No upcoming reminders.</div>';
      return;
    }
    list.forEach(r => {
      const row = document.createElement("div");
      row.className = "list-item";
      const mins = Math.max(0, Math.round((r.startTimeMs - Date.now()) / 60000));
      const when = new Date(r.startTimeMs).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
      const info = document.createElement("div");
      const title = document.createElement("div");
      title.className = "list-title";
      title.textContent = r.showTitle + " · " + r.channelName;
      const meta = document.createElement("div");
      meta.className = "list-meta";
      meta.textContent = when + (r.fired ? " (Alerted)" : " (in " + mins + "m, lead " + r.leadMinutes + "m)");
      info.appendChild(title);
      info.appendChild(meta);
      const del = document.createElement("button");
      del.type = "button";
      del.className = "small danger";
      del.textContent = "Cancel";
      del.onclick = async () => {
        const res = await fetch("/api/reminders/delete", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ id: r.id })
        });
        const data = await res.json();
        if (data.reminders) renderRemindersList(data.reminders);
      };
      row.appendChild(info);
      row.appendChild(del);
      box.appendChild(row);
    });
  }

  async function refreshAssistantPanel() {
    updateAssistantModelSummary();
    try {
      const res = await fetch("/api/assistant/status");
      if (!res.ok) return;
      const data = await res.json();
      if (data.assistant) {
        renderAssistantHistory(data.assistant.history || []);
        const statusEl = document.getElementById("asstStatus");
        if (statusEl && !pendingUserBubble) {
          statusEl.textContent = data.assistant.errorMessage || data.assistant.phase || "Ready";
        }
        if (data.assistant.localTts) renderLocalTtsStatus(data.assistant.localTts);
        if (data.assistant.localLlm) renderLocalLlmStatus(data.assistant.localLlm);
      }
      if (data.reminders) renderRemindersList(data.reminders);
    } catch (_) {}
  }

  async function askAssistant(payload) {
    const statusEl = document.getElementById("asstStatus");
    if (statusEl) statusEl.textContent = "Thinking…";
    pendingUserBubble = {
      text: payload.text || "🎤 Voice message…",
      timestampMs: Date.now(),
      error: null
    };
    renderAssistantHistory(cachedChatHistory);
    try {
      const speakOnTv = document.getElementById("asstSpeakTv").checked;
      const returnAudio = document.getElementById("asstPlayHere").checked;
      const includeScreen = Boolean(document.getElementById("asstIncludeScreen")?.checked);
      const res = await fetch("/api/assistant/ask", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(Object.assign({}, payload, { speakOnTv, returnAudio, includeScreen }))
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      pendingUserBubble = null;
      if (statusEl) statusEl.textContent = "Ready";
      if (data.audioBase64) {
        const expectedAssistantIdx = cachedChatHistory.length + 1;
        lastAudioByIndex[expectedAssistantIdx] = {
          b64: data.audioBase64,
          mime: data.audioMimeType || "audio/mpeg"
        };
        if (returnAudio) {
          const a = new Audio("data:" + (data.audioMimeType || "audio/mpeg") + ";base64," + data.audioBase64);
          a.play().catch(() => {});
        }
      }
      await refreshAssistantPanel();
    } catch (err) {
      pendingUserBubble = {
        text: payload.text || "🎤 Voice message",
        timestampMs: Date.now(),
        error: "Error: " + err.message
      };
      if (statusEl) statusEl.textContent = "Error: " + err.message;
      renderAssistantHistory(cachedChatHistory);
      setTimeout(() => {
        if (pendingUserBubble && pendingUserBubble.error) {
          pendingUserBubble = null;
          renderAssistantHistory(cachedChatHistory);
        }
      }, 6000);
    }
  }

  document.getElementById("btnAsstAsk").onclick = () => {
    const inp = document.getElementById("asstTextInput");
    const txt = inp.value.trim();
    if (!txt) return;
    inp.value = "";
    askAssistant({ text: txt });
  };
  document.getElementById("asstTextInput").addEventListener("keydown", e => {
    if (e.key === "Enter") { e.preventDefault(); document.getElementById("btnAsstAsk").click(); }
  });
  document.getElementById("btnRemoteOpenChat").onclick = () => switchTab("assistant");
  document.getElementById("btnAsstGotoModels").onclick = () => {
    switchTab("settings");
    const card = document.getElementById("card-assistant-settings");
    if (card) card.scrollIntoView({ behavior: "smooth" });
  };
  document.getElementById("btnRemoteChatSend").onclick = () => {
    const inp = document.getElementById("remoteChatInput");
    const txt = inp.value.trim();
    if (!txt) return;
    inp.value = "";
    askAssistant({ text: txt });
  };
  document.getElementById("remoteChatInput").addEventListener("keydown", e => {
    if (e.key === "Enter") { e.preventDefault(); document.getElementById("btnRemoteChatSend").click(); }
  });
  document.querySelectorAll("[data-asst-prompt]").forEach(btn => {
    btn.addEventListener("click", () => askAssistant({ text: btn.getAttribute("data-asst-prompt") }));
  });
  document.getElementById("btnAsstClear").onclick = async () => {
    pendingUserBubble = null;
    lastAudioByIndex = {};
    await fetch("/api/assistant/clear", { method: "POST" });
    refreshAssistantPanel();
  };
  document.getElementById("btnAsstMic").onclick = async () => {
    const btn = document.getElementById("btnAsstMic");
    const statusEl = document.getElementById("asstStatus");
    if (mediaRec && mediaRec.state === "recording") {
      mediaRec.stop();
      btn.textContent = "🎤";
      return;
    }
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      statusEl.textContent = "Browser mic requires HTTPS/localhost — type your request or use TV mic.";
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      mediaChunks = [];
      mediaRec = new MediaRecorder(stream);
      mediaRec.ondataavailable = e => { if (e.data && e.data.size > 0) mediaChunks.push(e.data); };
      mediaRec.onstop = () => {
        stream.getTracks().forEach(t => t.stop());
        const blob = new Blob(mediaChunks, { type: mediaRec.mimeType || "audio/webm" });
        const reader = new FileReader();
        reader.onloadend = () => {
          const out = String(reader.result || "");
          const b64 = out.includes(",") ? out.split(",")[1] : out;
          askAssistant({ audioBase64: b64, filename: "voice.webm", mimeType: blob.type || "audio/webm" });
        };
        reader.readAsDataURL(blob);
      };
      mediaRec.start();
      btn.textContent = "Stop & Send";
      statusEl.textContent = "Listening…";
    } catch (err) {
      statusEl.textContent = "Mic error: " + err.message;
    }
  };
  document.getElementById("btnAddReminder").onclick = async () => {
    const showTitle = document.getElementById("remShowTitle").value.trim();
    const channelName = document.getElementById("remChannelName").value.trim();
    const mins = Math.max(1, Number(document.getElementById("remMinutesFromNow").value) || 5);
    const lead = Math.max(0, Number(document.getElementById("remLeadMinutes").value) || 1);
    if (!showTitle) { document.getElementById("asstStatus").textContent = "Enter a show title"; return; }
    const res = await fetch("/api/reminders", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ showTitle, channelName, streamId: "", startTimeMs: Date.now() + mins * 60000, leadMinutes: lead })
    });
    const data = await res.json();
    if (data.reminders) renderRemindersList(data.reminders);
    document.getElementById("remShowTitle").value = "";
  };

  document.getElementById("chSearchInput").addEventListener("input", () => {
    if (chSearchTimer) clearTimeout(chSearchTimer);
    chSearchTimer = setTimeout(loadChannels, 200);
  });
  document.getElementById("chCategorySelect").onchange = loadChannels;
  document.getElementById("btnChReload").onclick = loadChannels;
  document.querySelectorAll("[data-ch-filter]").forEach(btn => {
    btn.addEventListener("click", () => {
      chFilterMode = btn.getAttribute("data-ch-filter");
      document.querySelectorAll("[data-ch-filter]").forEach(b => b.className = "pill" + (b === btn ? " active" : ""));
      loadChannels();
    });
  });

  document.getElementById("btnNetScan").onclick = () => wifiAction({ action: "scan" });
  document.getElementById("btnNetTravelFallback").onclick = () => wifiAction({ action: "try_travel_fallback" });
  document.getElementById("btnNetSystemWifi").onclick = () => wifiAction({ action: "open_system" });
  document.getElementById("btnNetRefresh").onclick = refreshWifiPanel;
  document.getElementById("btnOpenPortalTv").onclick = () => wifiAction({ action: "open_portal" });
  document.getElementById("btnNetConnect").onclick = () => {
    wifiAction({
      action: "connect",
      ssid: document.getElementById("netSsidInput").value.trim(),
      security: document.getElementById("netSecuritySelect").value,
      passphrase: document.getElementById("netPassInput").value
    });
  };
  document.getElementById("btnRunDiag").onclick = async () => {
    document.getElementById("diagSummary").textContent = "Running checks…";
    try {
      const res = await fetch("/api/diagnostics", { method: "POST" });
      const report = await res.json();
      if (!res.ok) throw new Error(report.error || ("HTTP " + res.status));
      appState.diagnostics = report;
      renderDiagnostics(report);
    } catch (err) {
      document.getElementById("diagSummary").textContent = "Error: " + err.message;
    }
  };
  document.getElementById("btnNetTsConnect").onclick = () => tailscaleAction("connect").then(() => renderWifiPanel(appState.wifi));
  document.getElementById("btnNetTsDisconnect").onclick = () => tailscaleAction("disconnect").then(() => renderWifiPanel(appState.wifi));
  document.getElementById("btnNetTsLogout").onclick = () => tailscaleAction("logout").then(() => renderWifiPanel(appState.wifi));
  document.getElementById("f-tailscaleRemoteAdb").onchange = (e) => {
    draft.tailscaleRemoteAdb = e.target.checked;
    patchSettings({ tailscaleRemoteAdb: draft.tailscaleRemoteAdb });
  };

  function renderTailscalePower(ts) {
    if (!ts) return;
    const portalEl = document.getElementById("netTsWebPortal");
    if (portalEl) {
      portalEl.innerHTML = "";
      if (ts.tailnetWebUrl) {
        const a = document.createElement("a");
        a.href = ts.tailnetWebUrl;
        a.target = "_blank";
        a.rel = "noopener";
        a.style.color = "var(--accent)";
        a.textContent = "Tailnet Web UI: " + ts.tailnetWebUrl;
        portalEl.appendChild(a);
        if (ts.forwardProxyAddr) {
          const sp = document.createElement("span");
          sp.textContent = " · Proxy: " + ts.forwardProxyAddr;
          portalEl.appendChild(sp);
        }
      }
    }
    const sel = document.getElementById("netTsExitSelect");
    if (sel) {
      sel.innerHTML = '<option value="">Off (Direct Internet)</option>';
      (ts.exitNodes || []).forEach(n => {
        const opt = document.createElement("option");
        opt.value = n.id;
        opt.textContent = n.hostName + (n.online ? "" : " (offline)") + (n.active ? " · Active" : "");
        if (n.active || (ts.activeExitNodeId && ts.activeExitNodeId === n.id)) opt.selected = true;
        sel.appendChild(opt);
      });
    }
    const adbChk = document.getElementById("chkNetTsAdb");
    const adbMeta = document.getElementById("netTsAdbMeta");
    if (adbChk) adbChk.checked = Boolean(ts.remoteAdbEnabled);
    if (adbMeta) adbMeta.textContent = ts.remoteAdbEnabled && ts.remoteAdbAddress ? ("adb connect " + ts.remoteAdbAddress) : "Off";

    const svcBox = document.getElementById("netTsServicesBox");
    if (svcBox) {
      svcBox.innerHTML = "";
      const svcs = ts.discoveredServices || [];
      if (svcs.length) {
        const lbl = document.createElement("label");
        lbl.className = "lbl";
        lbl.textContent = "Discovered Tailnet Services";
        svcBox.appendChild(lbl);
        svcs.forEach(s => {
          const row = document.createElement("div");
          row.className = "list-item";
          const l = document.createElement("div");
          const t = document.createElement("div");
          t.className = "list-title";
          t.textContent = s.name + " · " + s.hostName;
          const m = document.createElement("div");
          m.className = "list-meta";
          m.textContent = s.url + (s.version ? (" (" + s.version + ")") : "");
          l.appendChild(t);
          l.appendChild(m);
          row.appendChild(l);
          if (s.kind === "ollama" || s.kind === "openai") {
            const b = document.createElement("button");
            b.type = "button";
            b.className = "small primary";
            b.textContent = "Use LLM";
            b.onclick = () => patchSettings({ assistantBaseUrl: s.url });
            row.appendChild(b);
          }
          svcBox.appendChild(row);
        });
      }
    }

    const peersBox = document.getElementById("netTsPeersBox");
    if (peersBox) {
      peersBox.innerHTML = "";
      const peers = ts.tvPeers || [];
      if (peers.length) {
        const lbl = document.createElement("label");
        lbl.className = "lbl";
        lbl.textContent = "Multi-Room Xtream TVs";
        peersBox.appendChild(lbl);
        peers.forEach(p => {
          const row = document.createElement("div");
          row.className = "list-item";
          const l = document.createElement("div");
          const t = document.createElement("div");
          t.className = "list-title";
          t.textContent = p.hostName + (p.online ? "" : " (offline)");
          const m = document.createElement("div");
          m.className = "list-meta";
          m.textContent = p.ip || p.dnsName;
          l.appendChild(t);
          l.appendChild(m);
          const ctrls = document.createElement("div");
          ctrls.style.display = "flex";
          ctrls.style.gap = "4px";
          [["⏯", "pause"], ["■", "stop"], ["⏾", "sleep"]].forEach(([sym, act]) => {
            const b = document.createElement("button");
            b.type = "button";
            b.className = "small";
            b.textContent = sym;
            b.onclick = async () => {
              const r = await fetch("/api/tailscale/peers/control", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ peer: p.hostName, action: act })
              });
              const d = await r.json();
              showRootMsg("netTsPowerMsg", d.message || d.error || "Done", r.ok);
            };
            ctrls.appendChild(b);
          });
          row.appendChild(l);
          row.appendChild(ctrls);
          peersBox.appendChild(row);
        });
      }
    }

    const dropBox = document.getElementById("netTsTaildropBox");
    if (dropBox) {
      dropBox.innerHTML = "";
      const files = ts.waitingTaildropFiles || [];
      if (!files.length) {
        dropBox.innerHTML = '<div class="list-meta">No files waiting.</div>';
      } else {
        files.forEach(f => {
          const row = document.createElement("div");
          row.className = "list-item";
          const l = document.createElement("div");
          const t = document.createElement("div");
          t.className = "list-title";
          t.textContent = f.name;
          const m = document.createElement("div");
          m.className = "list-meta";
          m.textContent = Math.round((f.sizeBytes || 0) / 1024) + " KB";
          l.appendChild(t);
          l.appendChild(m);
          const ctrls = document.createElement("div");
          ctrls.style.display = "flex";
          ctrls.style.gap = "4px";
          const saveBtn = document.createElement("button");
          saveBtn.type = "button";
          saveBtn.className = "small primary";
          const lower = (f.name || "").toLowerCase();
          saveBtn.textContent = lower.endsWith(".apk") ? "Install" : (lower.endsWith(".json") ? "Apply" : "Save");
          saveBtn.onclick = async () => {
            const r = await fetch("/api/tailscale/taildrop/receive", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ name: f.name, autoApply: lower.endsWith(".json"), installApk: lower.endsWith(".apk") })
            });
            const d = await r.json();
            if (d.tailscale) renderTailscalePower(d.tailscale);
            showRootMsg("netTsPowerMsg", d.message || d.error || "Done", r.ok);
          };
          const delBtn = document.createElement("button");
          delBtn.type = "button";
          delBtn.className = "small danger";
          delBtn.textContent = "×";
          delBtn.onclick = async () => {
            const r = await fetch("/api/tailscale/taildrop/delete", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ name: f.name })
            });
            const d = await r.json();
            if (d.tailscale) renderTailscalePower(d.tailscale);
          };
          ctrls.appendChild(saveBtn);
          ctrls.appendChild(delBtn);
          row.appendChild(l);
          row.appendChild(ctrls);
          dropBox.appendChild(row);
        });
      }
    }
  }

  async function refreshTailscalePower() {
    try {
      const res = await fetch("/api/tailscale/status");
      if (!res.ok) return;
      const d = await res.json();
      if (d.tailscale) {
        appState.tailscale = d.tailscale;
        renderTailscalePower(d.tailscale);
      }
    } catch (_) {}
  }

  document.getElementById("btnTsScanServices").onclick = async () => {
    showRootMsg("netTsPowerMsg", "Scanning tailnet services…", true);
    const r = await fetch("/api/tailscale/discover", { method: "POST" });
    const d = await r.json();
    if (d.tailscale) renderTailscalePower(d.tailscale);
    showRootMsg("netTsPowerMsg", "Found " + (d.count || 0) + " service(s)", r.ok);
  };
  document.getElementById("btnTsApplyExit").onclick = async () => {
    const val = document.getElementById("netTsExitSelect").value;
    const r = await fetch("/api/tailscale/exit-node", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ exitNode: val })
    });
    const d = await r.json();
    if (d.tailscale) renderTailscalePower(d.tailscale);
    showRootMsg("netTsPowerMsg", d.message || d.error || "Done", r.ok);
  };
  document.getElementById("chkNetTsAdb").onchange = async (e) => {
    const r = await fetch("/api/tailscale/remote-adb", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ enabled: e.target.checked })
    });
    const d = await r.json();
    if (d.tailscale) renderTailscalePower(d.tailscale);
    showRootMsg("netTsPowerMsg", d.message || d.error || "Done", r.ok);
  };
  document.getElementById("btnTsRefreshDrop").onclick = refreshTailscalePower;

  document.getElementById("btnRefreshScreen").onclick = refreshTvScreen;
  document.getElementById("chkAutoScreen").onchange = (e) => {
    if (autoScreenTimer) { clearInterval(autoScreenTimer); autoScreenTimer = null; }
    if (e.target.checked) {
      refreshTvScreen();
      autoScreenTimer = setInterval(refreshTvScreen, 3000);
    }
  };
  document.getElementById("btnRootRefresh").onclick = refreshRootHealth;
  document.getElementById("btnRootKillBg").onclick = async () => {
    try {
      const res = await fetch("/api/root/maintenance", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "kill_background" })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.health) renderRootHealth(data.health);
      showRootMsg("rootHealthMsg", data.message || "Done", true);
    } catch (err) {
      showRootMsg("rootHealthMsg", err.message, false);
    }
  };
  document.getElementById("btnRootZram1g").onclick = async () => {
    try {
      const res = await fetch("/api/root/maintenance", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "resize_zram", value: 1024 })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.health) renderRootHealth(data.health);
      showRootMsg("rootHealthMsg", data.message || "ZRAM updated", true);
    } catch (err) {
      showRootMsg("rootHealthMsg", err.message, false);
    }
  };
  function renderOtaStatus(ota) {
    const el = document.getElementById("otaStatus");
    if (!el || !ota) return;
    if (ota.status === "AVAILABLE") el.textContent = "Update available: " + ota.tagName + " (current v" + ota.currentVersion + ")";
    else if (ota.status === "UP_TO_DATE") el.textContent = "Up to date (" + ota.latestTag + ")";
    else if (ota.status === "DOWNLOADING") el.textContent = (ota.stage || "Downloading…") + " " + (ota.progressPercent || 0) + "%";
    else if (ota.status === "INSTALLING") el.textContent = "Installing " + ota.tagName + "…";
    else if (ota.status === "INSTALLED") el.textContent = "Installed " + ota.tagName + "!";
    else if (ota.status === "ERROR") el.textContent = "Error: " + (ota.message || "failed");
    else el.textContent = "Current v" + (ota.currentVersion || "?");
  }

  document.getElementById("btnOtaCheck").onclick = async () => {
    await patchSettings({
      otaGithubRepo: document.getElementById("f-otaGithubRepo").value,
      otaGithubToken: document.getElementById("f-otaGithubToken").value
    });
    const el = document.getElementById("otaStatus");
    if (el) el.textContent = "Checking GitHub Releases…";
    try {
      const res = await fetch("/api/ota/check", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      renderOtaStatus(data.ota);
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
    }
  };

  document.getElementById("btnOtaInstall").onclick = async () => {
    const el = document.getElementById("otaStatus");
    if (el) el.textContent = "Downloading, verifying SHA-256 & installing…";
    try {
      const res = await fetch("/api/ota/install", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      renderOtaStatus(data.ota);
      setToast("OTA update installed! Relaunching…", "ok");
    } catch (err) {
      if (el) el.textContent = "Error: " + err.message;
    }
  };

  async function refreshFeedbackLog() {
    try {
      const res = await fetch("/api/assistant/feedback");
      if (!res.ok) return;
      const data = await res.json();
      const badge = document.getElementById("feedbackSummaryBadge");
      if (badge) badge.textContent = "LFM2 Feedback: " + data.total + " logged (" + data.good + " 👍, " + data.corrected + " fixed)";
      const box = document.getElementById("feedbackList");
      if (!box) return;
      box.innerHTML = "";
      (data.entries || []).slice(0, 20).forEach(e => {
        const row = document.createElement("div");
        row.className = "list-item";
        const info = document.createElement("div");
        const title = document.createElement("div");
        title.className = "list-title";
        title.textContent = e.userText;
        const meta = document.createElement("div");
        meta.className = "list-meta";
        const tcText = (e.toolCalls || []).map(t => t.name + "(" + t.argumentsJson + ")").join(", ") || "no tool";
        meta.textContent = e.source + " · " + tcText + " · [" + e.rating + "]";
        info.appendChild(title);
        info.appendChild(meta);
        row.appendChild(info);
        const btns = document.createElement("div");
        btns.className = "btn-row";
        btns.style.marginTop = "0";
        const goodBtn = document.createElement("button");
        goodBtn.type = "button";
        goodBtn.className = "small";
        goodBtn.textContent = "👍";
        goodBtn.onclick = async () => {
          await fetch("/api/assistant/feedback/rate", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: e.id, rating: "good" })
          });
          refreshFeedbackLog();
        };
        const fixBtn = document.createElement("button");
        fixBtn.type = "button";
        fixBtn.className = "small";
        fixBtn.textContent = "✎ Fix";
        fixBtn.onclick = async () => {
          const tool = prompt("Correct tool name (blank = text reply):", e.correctedTool || ((e.toolCalls && e.toolCalls[0]) ? e.toolCalls[0].name : ""));
          if (tool === null) return;
          const args = tool.trim() ? (prompt("Correct JSON arguments:", e.correctedArgsJson || ((e.toolCalls && e.toolCalls[0]) ? e.toolCalls[0].argumentsJson : "{}")) || "{}") : "{}";
          await fetch("/api/assistant/feedback/rate", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: e.id, rating: "corrected", correctedTool: tool.trim(), correctedArgsJson: args })
          });
          refreshFeedbackLog();
        };
        btns.appendChild(goodBtn);
        btns.appendChild(fixBtn);
        row.appendChild(btns);
        box.appendChild(row);
      });
    } catch (_) {}
  }

  document.getElementById("btnFeedbackRefresh").onclick = refreshFeedbackLog;
  document.getElementById("btnFeedbackClear").onclick = async () => {
    await fetch("/api/assistant/feedback/clear", { method: "POST" });
    refreshFeedbackLog();
  };

  document.getElementById("btnRootReboot").onclick = async () => {
    if (!confirm("Reboot the Fire TV Stick now?")) return;
    try {
      const res = await fetch("/api/root/maintenance", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "reboot" })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      showRootMsg("rootHealthMsg", data.message || "Rebooting…", true);
    } catch (err) {
      showRootMsg("rootHealthMsg", err.message, false);
    }
  };
  document.getElementById("f-buttonRemapEnabled").onchange = (e) => {
    draft.buttonRemapEnabled = e.target.checked;
    patchSettings({ buttonRemapEnabled: draft.buttonRemapEnabled }).then(() => setTimeout(refreshRootHealth, 400));
  };
  document.getElementById("f-trimAmazonAppsOnBoot").onchange = (e) => {
    draft.trimAmazonAppsOnBoot = e.target.checked;
    patchSettings({ trimAmazonAppsOnBoot: draft.trimAmazonAppsOnBoot });
  };
  async function refreshAmazonBloat() {
    const el = document.getElementById("amazonBloatSummary");
    if (!el) return;
    try {
      const res = await fetch("/api/root/amazon-bloat");
      if (!res.ok) return;
      const data = await res.json();
      const apps = (data.apps || []).filter(a => a.installed);
      const safeEnabled = apps.filter(a => a.permanentDisableSafe && a.enabled).length;
      const safeDisabled = apps.filter(a => a.permanentDisableSafe && !a.enabled).length;
      const running = apps.filter(a => a.running).length;
      el.textContent = "Safe bloat: " + safeDisabled + " disabled, " + safeEnabled + " enabled · " + running + " tracked Amazon process(es) running";
    } catch (_) {}
  }
  async function amazonBloatAction(action) {
    try {
      const res = await fetch("/api/root/amazon-bloat", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      showRootMsg("rootHealthMsg", data.message || "Done", true);
      refreshAmazonBloat();
      refreshRootHealth();
    } catch (err) {
      showRootMsg("rootHealthMsg", err.message, false);
    }
  }
  document.getElementById("btnAmazonTrimNow").onclick = () => amazonBloatAction("trim_now");
  document.getElementById("btnTurboOptimize").onclick = async () => {
    showRootMsg("amazonBloatSummary", "Running Turbo Optimize (AOT compile + 0.25x animations + VM + RAM)…", true);
    try {
      const r = await fetch("/api/root/maintenance", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "turbo_optimize", value: 25 })
      });
      const d = await r.json();
      showRootMsg("amazonBloatSummary", d.message || (d.ok ? "Optimized" : "Failed"), Boolean(d.ok));
      if (d.health) renderRootHealth(d.health);
    } catch (e) {
      showRootMsg("amazonBloatSummary", "Turbo optimize error: " + e.message, false);
    }
  };
  document.getElementById("btnAmazonDisableBloat").onclick = () => {
    if (confirm("Disable safe Fire OS bloat apps (Photos screensaver, Music, Shopping, Freevee, Ads, Alexa Alerts)? Prime Video and Settings stay untouched.")) {
      amazonBloatAction("disable_bloat");
    }
  };
  document.getElementById("btnAmazonEnableBloat").onclick = () => amazonBloatAction("enable_bloat");

  async function refreshHarnessPanel() {
    const appsBox = document.getElementById("harnessAppsList");
    const scBox = document.getElementById("harnessShortcutsList");
    if (!appsBox || !scBox) return;
    try {
      const res = await fetch("/api/harness/manifest");
      if (!res.ok) return;
      const m = await res.json();
      appsBox.innerHTML = "";
      (m.apps || []).slice(0, 24).forEach(app => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "pill";
        b.textContent = app.label;
        b.onclick = async () => {
          const r = await fetch("/api/apps/launch", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ packageName: app.packageName })
          });
          const d = await r.json();
          showRootMsg("dlMsg", d.message || (d.ok ? "Launched" : "Failed"), Boolean(d.ok));
        };
        appsBox.appendChild(b);
      });
      renderHarnessShortcuts(m.shortcuts || []);
    } catch (_) {}
  }

  function renderHarnessShortcuts(list) {
    const scBox = document.getElementById("harnessShortcutsList");
    if (!scBox) return;
    scBox.innerHTML = "";
    list.forEach(sc => {
      const row = document.createElement("div");
      row.className = "list-item";
      const left = document.createElement("div");
      const t = document.createElement("div");
      t.className = "list-title";
      t.textContent = sc.name + (sc.builtIn ? " · Built-in" : "");
      const meta = document.createElement("div");
      meta.className = "list-meta";
      meta.textContent = sc.uriTemplate;
      left.appendChild(t);
      left.appendChild(meta);
      const right = document.createElement("div");
      right.style.display = "flex";
      right.style.gap = "6px";
      right.style.alignItems = "center";
      let paramInp = null;
      if (sc.uriTemplate.includes("{")) {
        paramInp = document.createElement("input");
        paramInp.type = "text";
        paramInp.placeholder = "param";
        paramInp.style.width = "100px";
        paramInp.style.padding = "5px 8px";
        paramInp.style.fontSize = "12px";
        right.appendChild(paramInp);
      }
      const runBtn = document.createElement("button");
      runBtn.type = "button";
      runBtn.className = "small primary";
      runBtn.textContent = "Run";
      runBtn.onclick = async () => {
        const param = paramInp ? paramInp.value.trim() : "";
        const r = await fetch("/api/harness/shortcuts/run", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ id: sc.id, param })
        });
        const d = await r.json();
        showRootMsg("dlMsg", d.message || (d.ok ? "Opened" : "Failed"), Boolean(d.ok));
      };
      right.appendChild(runBtn);
      if (!sc.builtIn) {
        const delBtn = document.createElement("button");
        delBtn.type = "button";
        delBtn.className = "small danger";
        delBtn.textContent = "×";
        delBtn.onclick = async () => {
          const r = await fetch("/api/harness/shortcuts/delete", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ id: sc.id })
          });
          const d = await r.json();
          if (d.shortcuts) renderHarnessShortcuts(d.shortcuts);
        };
        right.appendChild(delBtn);
      }
      row.appendChild(left);
      row.appendChild(right);
      scBox.appendChild(row);
    });
  }

  document.getElementById("btnDlOpen").onclick = async () => {
    const uri = document.getElementById("dlUriInput").value.trim();
    if (!uri) { showRootMsg("dlMsg", "Enter a deep-link URI first", false); return; }
    const r = await fetch("/api/deeplink", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ uri })
    });
    const d = await r.json();
    showRootMsg("dlMsg", d.message || d.error || "Done", Boolean(d.ok));
  };
  document.getElementById("btnAddShortcut").onclick = async () => {
    const name = document.getElementById("scNameInput").value.trim();
    const uriTemplate = document.getElementById("scUriInput").value.trim();
    const packageName = document.getElementById("scPkgInput").value.trim();
    const r = await fetch("/api/harness/shortcuts", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name, uriTemplate, packageName })
    });
    const d = await r.json();
    if (!r.ok) { showRootMsg("dlMsg", d.error || "Failed to save shortcut", false); return; }
    document.getElementById("scNameInput").value = "";
    document.getElementById("scUriInput").value = "";
    document.getElementById("scPkgInput").value = "";
    if (d.shortcuts) renderHarnessShortcuts(d.shortcuts);
    showRootMsg("dlMsg", "Saved shortcut '" + name + "'", true);
  };
  document.getElementById("btnSettingsDnsApply").onclick = () => {
    applyRootDns(document.getElementById("f-privateDnsHost").value.trim(), "rootHealthMsg");
  };
  document.getElementById("btnNetDnsApply").onclick = () => {
    applyRootDns(document.getElementById("netDnsInput").value.trim(), "netDnsMsg");
  };
  document.querySelectorAll("[data-dns-preset]").forEach(btn => {
    btn.addEventListener("click", () => {
      const val = btn.getAttribute("data-dns-preset") || "";
      document.getElementById("netDnsInput").value = val;
      applyRootDns(val, "netDnsMsg");
    });
  });
  document.getElementById("btnNetMacRandom").onclick = () => {
    const bytes = new Uint8Array(6);
    if (window.crypto && window.crypto.getRandomValues) window.crypto.getRandomValues(bytes);
    else for (let i = 0; i < 6; i++) bytes[i] = Math.floor(Math.random() * 256);
    bytes[0] = (bytes[0] & 0xfe) | 0x02;
    const mac = Array.from(bytes).map(b => b.toString(16).padStart(2, "0")).join(":");
    document.getElementById("netMacInput").value = mac;
  };
  document.getElementById("btnNetMacApply").onclick = async () => {
    const mac = document.getElementById("netMacInput").value.trim();
    if (!mac) { showRootMsg("netMacMsg", "Enter or randomize a MAC address first", false); return; }
    if (!confirm("Change wlan0 MAC to " + mac + "? Wi-Fi will reconnect briefly.")) return;
    try {
      const res = await fetch("/api/root/mac", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "spoof", mac })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.health) renderRootHealth(data.health);
      showRootMsg("netMacMsg", data.message || "MAC updated", true);
    } catch (err) {
      showRootMsg("netMacMsg", err.message, false);
    }
  };
  document.getElementById("btnNetMacRestore").onclick = async () => {
    if (!confirm("Restore factory Wi-Fi MAC? Wi-Fi will reconnect briefly.")) return;
    try {
      const res = await fetch("/api/root/mac", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "restore" })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      if (data.health) renderRootHealth(data.health);
      showRootMsg("netMacMsg", data.message || "Factory MAC restored", true);
    } catch (err) {
      showRootMsg("netMacMsg", err.message, false);
    }
  };
  document.getElementById("btnRevealWifiCreds").onclick = async () => {
    const box = document.getElementById("netWifiCredsBox");
    box.innerHTML = '<div class="list-meta">Reading WifiConfigStore.xml…</div>';
    try {
      const res = await fetch("/api/root/wifi-credentials");
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      lastWifiCreds = data.credentials || [];
      box.innerHTML = "";
      if (!lastWifiCreds.length) {
        box.innerHTML = '<div class="list-meta">No saved networks found.</div>';
        return;
      }
      lastWifiCreds.forEach(c => {
        const item = document.createElement("div");
        item.className = "list-item";
        const l = document.createElement("div");
        const t = document.createElement("div");
        t.className = "list-title";
        t.textContent = c.ssid + " (" + c.security + ")";
        const m = document.createElement("div");
        m.className = "list-meta";
        m.textContent = c.passphrase ? ("Password: " + c.passphrase) : "Open network";
        l.appendChild(t);
        l.appendChild(m);
        item.appendChild(l);
        box.appendChild(item);
      });
      document.getElementById("btnDownloadWifiCreds").style.display = "inline-flex";
    } catch (err) {
      box.innerHTML = "";
      const d = document.createElement("div");
      d.className = "msg err";
      d.textContent = err.message;
      box.appendChild(d);
    }
  };
  document.getElementById("btnDownloadWifiCreds").onclick = () => {
    if (!lastWifiCreds) return;
    const blob = new Blob([JSON.stringify(lastWifiCreds, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "wifi-credentials-backup.json";
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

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

  function fmtMs(ms) {
    const s = Math.max(0, Math.floor((ms || 0) / 1000));
    const m = Math.floor(s / 60);
    const r = s % 60;
    return m + ":" + String(r).padStart(2, "0");
  }

  let selectedCurateMood = "";
  document.querySelectorAll("#aiCuratorMoodRow [data-curate-mood]").forEach(btn => {
    btn.addEventListener("click", () => {
      selectedCurateMood = btn.getAttribute("data-curate-mood") || "";
      document.querySelectorAll("#aiCuratorMoodRow [data-curate-mood]").forEach(b => b.classList.remove("active"));
      btn.classList.add("active");
    });
  });

  const btnXRay = document.getElementById("btnAiXRay");
  if (btnXRay) btnXRay.addEventListener("click", async () => {
    const out = document.getElementById("aiToolOutput");
    const thumb = document.getElementById("aiXRayThumb");
    if (thumb) thumb.style.display = "none";
    out.textContent = "Inspecting current stream…";
    try {
      const res = await fetch("/api/ai/xray", { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      let txt = data.title + " (" + data.source + ")\n" + data.summary;
      if (data.entities && data.entities.length) {
        txt += "\n\n" + data.entities.map(e => "• " + e.name + (e.detail ? " — " + e.detail : "")).join("\n");
      }
      out.textContent = txt;
      if (thumb && data.thumbnailDataUrl) {
        thumb.src = data.thumbnailDataUrl;
        thumb.style.display = "block";
      }
    } catch (err) {
      out.textContent = "Error: " + err.message;
    }
  });

  const btnCurate = document.getElementById("btnAiCurate");
  if (btnCurate) btnCurate.addEventListener("click", async () => {
    const out = document.getElementById("aiToolOutput");
    const list = document.getElementById("aiCuratorList");
    out.textContent = "Picking best things to watch…";
    list.innerHTML = "";
    try {
      const res = await fetch("/api/ai/curate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ mood: selectedCurateMood, force: true })
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      out.textContent = (data.headline || "Tonight's Picks") + " · " + (data.source || "");
      (data.picks || []).forEach(p => {
        const row = document.createElement("button");
        row.type = "button";
        row.className = "small";
        row.style.textAlign = "left";
        row.textContent = "[" + (p.badge || p.kind) + "] " + p.title + " — " + p.reason;
        row.addEventListener("click", async () => {
          await fetch("/api/ai/curate/play", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ kind: p.kind, targetId: p.targetId })
          });
          setToast("Playing " + p.title, "ok");
        });
        list.appendChild(row);
      });
    } catch (err) {
      out.textContent = "Error: " + err.message;
    }
  });

  const btnCapSearch = document.getElementById("btnCaptionSearch");
  if (btnCapSearch) btnCapSearch.addEventListener("click", async () => {
    const q = (document.getElementById("captionSearchInput").value || "").trim();
    const box = document.getElementById("captionSearchResults");
    box.innerHTML = "<div class='list-meta'>Searching captions…</div>";
    try {
      const res = await fetch("/api/captions/search?q=" + encodeURIComponent(q));
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
      box.innerHTML = "";
      (data.highlights || []).slice(-6).reverse().forEach(hl => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "small";
        b.style.textAlign = "left";
        b.textContent = "✦ " + fmtMs(hl.timestampMs) + " — " + hl.label;
        b.addEventListener("click", () => fetch("/api/captions/jump", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ positionMs: hl.timestampMs, label: hl.label })
        }));
        box.appendChild(b);
      });
      (data.hits || []).forEach(h => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "small";
        b.style.textAlign = "left";
        b.textContent = fmtMs(h.startMs) + " — " + h.text;
        b.addEventListener("click", () => fetch("/api/captions/jump", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ positionMs: h.startMs, label: h.text })
        }));
        box.appendChild(b);
      });
      if (!box.children.length) {
        box.innerHTML = "<div class='list-meta'>No matching captions or highlights yet (" + (data.cueCount || 0) + " cached).</div>";
      }
    } catch (err) {
      box.innerHTML = "<div class='list-meta'>Error: " + err.message + "</div>";
    }
  });

  renderAll();
  renderNowPlaying(appState.nowPlaying);
  if (appState.wifi) renderWifiPanel(appState.wifi);
  if (appState.diagnostics) renderDiagnostics(appState.diagnostics);
  switchTab(activeTab);
})();
</script>
</body>
</html>
"""
    }
}
