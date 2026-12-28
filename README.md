# Pip Pip

A dark-themed Android web browser (`com.farid.pippip`) with a Lemur-style top tab strip, rounded address bar, bundled MV3 **Pip Pip Agent** extension, content blocker, Incognito mode, Task Manager, and DevTools inspector.

## Key Features

- **Lemur-Style Dark Interface**: Deep charcoal theme, scrollable top tab strip with close buttons and pinned `+` new-tab button, circular tab-switcher chevron, rounded pill omnibox, toolbar Agent trigger, Extensions button, profile/Incognito chip, and overflow menu.
- **Built-in MV3 Pip Pip Agent (Auto-Installed)**: Bundled inside `app/src/main/assets/extensions/pip_pip_agent/` with chat panel, sanitized DOM snapshot, click, type, scroll, and navigate tools. Hard-capped at **25 steps** with an **always-visible Stop button**.
- **Strict Safety Guards (Enforced in Code)**:
  - Never reads or types into password, OTP, PIN, or payment card fields.
  - Detects CAPTCHAs and immediately hands control over to the user.
  - Displays an explicit **Approval Card** before pay, send, or delete actions.
  - Isolates all web page text inside untrusted nonce-tagged boundaries.
- **Server-Side AI Proxy (Zero Keys in APK)**: No user-facing API key or server URL fields exist in the app. Build-time `AGENT_SERVER_URL` routes requests to your Website Builder server (see `server/agent-proxy.mjs`), which keeps `GEMINI_API_KEY`, `GROQ_API_KEY`, and `OPENROUTER_API_KEY` server-side and uses free lanes only as backup if primary keys fail.
- **Privacy & Tools**: Request-level content blocker with filtering slider, WebRTC IP policy, Enhanced Dark Mode CSS injector, Incognito isolation, `chrome://extensions`, `chrome://task-manager`, `devtools://devtools`, and `chrome://flags`.

## CI / Signed arm64-v8a Release

GitHub Actions (`.github/workflows/build.yml`) runs on free `ubuntu-latest`:

1. Runs `scripts/audit.sh` pre-build audit.
2. Runs JVM unit tests (`./gradlew :app:testDebugUnitTest`).
3. Builds and signs an **arm64-only** APK using your pinned keystore from GitHub Secrets (`PIP_PIP_KEYSTORE_BASE64`, `PIP_PIP_KEYSTORE_PASSWORD`, `PIP_PIP_KEY_ALIAS`, `PIP_PIP_KEY_PASSWORD`) and optional `AGENT_SERVER_URL`.
4. Verifies signature with `apksigner` and publishes a signed release with SHA-256 checksum on tags or manual dispatch.
5. Writes exact failing error lines to the GitHub Job Summary on failure.

## License & Attribution

Licensed under the **GPL-2.0 License** — see [LICENSE](LICENSE). Built with gratitude to the open-source Chromium, Vanadium, and Titanium Browser contributors.