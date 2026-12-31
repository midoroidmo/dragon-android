# Dragon Android 🐉

Personal Android AI assistant + device bridge by [Leap](https://github.com/midoroidmo-007).

- Chat with free / no-key models, Auto picker with fallbacks
- **Dragon Bridge**: HTTP control server on the phone's Tailscale IP (port 18766), allowlist-only — screen, tap, swipe, key, text, screenshot, notifications, shell & Termux exec
- **MCP server** built in: Streamable HTTP `/mcp` + SSE `/sse`, 9 `phone_*` tools, same port and allowlist
- **Check for updates** button in the app menu (GitHub Releases)
- Accessibility + notification listener, voice replies, dark/light theme

🌐 Website: https://midoroidmo-007.github.io/dragon-android/
⬇️ Latest APK: https://github.com/midoroidmo-007/dragon-android/releases/latest

## Build
Needs JDK 17 + Android SDK build-tools 34. Signing passwords come from environment variables (never committed):

```bash
export DRAGON_KS_PASS=... DRAGON_KEY_PASS=...
bash build.sh
```

Latest release is public; old versions are kept in a private archive.
