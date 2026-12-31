# Dragon Android - Changelog

Rule (Mido, 2026-12-30): every version adds a changelog line in the source header
comment and in this file, so reviewers/other agents understand what changed and why.
Work this way from now on: update, comment, CHANGELOG.md, upload to GitHub
(github.com/midoroidmo/dragon-android, latest release only public; older archived privately;
midoroidmo-007/dragon-android kept as backup).

## v0.39 (2026-12-31)
- Shell-parity batch at Mido's word ("add everything Dragon is missing, closest
  to being shell"): /device (battery/charging/screen/settings/volume/storage/
  RAM/network), /settings read any global/system/secure key + curated screen/
  power set, /settings-set for system keys (needs Modify-system-settings
  grant), /apps, /launch, /open, /volume, /flashlight, /vibrate, /brightness,
  /files + /file-read/write/delete, /permissions report, exec cwd/timeout/
  stdin + PATH, MCP phone_device/phone_settings/phone_apps/phone_launch.
  Still impossible for a normal app: writing global/secure settings (incl.
  stay_on_while_plugged_in), dumpsys/pm shell-uid commands, root.

## v0.38 (2026-12-31)
- KelivoIN 4 removed at Mido's word: its console registration is closed and
  the only key is Kelivo's built-in one, so the models could never run in
  Dragon. Sean AI 4 kept (own key in Your keys). 51 models total.

## v0.37 (2026-12-31)
- Kelivo models: KelivoIN 4 (auto, Qwen3 8B, GLM-4 9B, Qwen3.5 4B via
  api.psycheas.top) + Sean AI 4 (DeepSeek V4 Pro, Gemini 3.1 Pro,
  DeepSeek V4.1 Flash, Rumeng Flash via speed.toter.me), 55 models total.
  Own key in Your keys (key_kelivo / key_sean), stored on the phone only;
  Kelivo's built-in key is NOT copied into Dragon.
- Updates back to github.com/midoroidmo/dragon-android (the new
  midoroidmo-007 repo had no push access from here; kept as backup, v0.36).
  Page stays open with no code gate.

## v0.36 (2026-12-31)
- Coarena free-key provider: 5 free models (GPT-6.2 Sol, GPT-6.1 Sol,
  GPT-6.1 Terra, GPT-6 Luna, DeepSeek V4.1 Flash) at the top of the picker
  and first in every Auto chain when a key is saved. The key is entered by
  Mido in Your keys and stored on the phone only, never in source.
- Repo moved to github.com/midoroidmo-007/dragon-android (the old
  midoroidmo account login was not available); in-app update check now
  points at the new repo, so install v0.36 manually once.
- Note: Coarena stores every request/response and may use them in licensed
  datasets, so do not send private material to Coarena models.

## v0.35 (2026-12-30)
- Header comments in MainActivity.java and DragonBridgeServer.java (what it is,
  bridge/MCP endpoints, version history, lag warning).
- This CHANGELOG.md added; release flow now ships it in the clean source zip and repo.

## v0.34
- Update notification: checks GitHub on app open, notifies once per new version.

## v0.33
- In-app update: Download & install inside Dragon, no browser link.

## v0.32
- Version footer in drawer/settings: "Dragon v0.32 - I love Muse".
- Old versions moved to private archive repo; public repo keeps latest only.

## v0.31
- Public GitHub repo + GitHub Pages site; in-app "Check for updates" button.
- Default allowlist emptied in public source.

## v0.30
- MCP server inside Dragon: Streamable HTTP /mcp + legacy SSE /sse, 9 phone_* tools,
  same port 18766 and IP allowlist; MCP menu dialog.

## v0.29
- Bridge binds the Tailscale (tun) interface, never carrier CGNAT (A25 fix).

## v0.28
- 42 models, Auto strongest-first with fallbacks.

## Earlier
- v0.14 agent loop + tools + memory; v0.15 Spaces + WhatsApp notifications;
  v0.16 Feed/Goals; v0.17 Arabic voice; v0.18 scrolling drawer; v0.19 nanoMuse-style UI;
  v0.20 /live screen page; v0.21 Live screen menu row; v0.22 JarvisClaw/Free.ai/Vireonix;
  v0.23 Flint/Nemotron VL/LLM7 + free-key providers (Groq/Gemini/OpenRouter/Cerebras/
  Mistral/NVIDIA); v0.24-v0.27 model picker/auto/allowlist refinements.
