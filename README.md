# Munsi Browser for Android

A privacy-first, open-source Android web browser rewritten in **Kotlin** and **Jetpack Compose** from the imported `munsi-browser` / Titanium Browser repository.

## Features

- **Tabbed Web Browsing & Incognito Mode**: Multi-tab `WebView` browser with separate Regular and Incognito (Off-the-Record) tab groups, desktop site toggle, find in page, share sheet, and optional bottom toolbar (`android-bottom-bar`).
- **Content Blocker & Quick Popup**: Real-time `shouldInterceptRequest` ad, tracker, and cryptominer blocking with per-site pause toggle, filtering mode slider (`No filtering`, `Basic`, `Optimal`, `Complete`), and live blocked/domain telemetry.
- **Extensions Manager (`chrome://extensions`)**: Manage Manifest V2 & V3 extensions, toggle **Allow in Incognito**, pin to toolbar, browse compatible stores (Chrome Web Store, Opera Add-ons, Edge Add-ons), and import local `manifest.json`, `.zip`, or `.crx` packages via Android's Storage Access Framework in **Developer mode**.
- **Built-in Companion Options**: **Titanium Extension** options for Enhanced Dark Mode CSS injection and external download manager routing.
- **Developer & Diagnostic Tools**:
  - `chrome://task-manager` — live memory, CPU, network count, process IDs, and **End process** action.
  - `devtools://devtools` — live Elements DOM snapshot, Console log capture & JavaScript evaluator, Network request blocker feed, and Cookies/`localStorage` viewer.
  - `chrome://flags` — experimental feature overrides.
  - `chrome://chrome-urls` — directory of all internal pages.
- **Privacy & Security (`chrome://settings`)**: WebRTC IP policy (`Disable non-proxied UDP`, `Default public interface only`, `Default`), third-party cookie blocking, Do Not Track, HTTPS-Only upgrades, JavaScript toggles, customizable privacy search engine (DuckDuckGo default), bookmarks, history, and one-tap data clearing.

## Building

This project uses Gradle (Kotlin DSL), AGP 9.1.1, Kotlin, Jetpack Compose, and Material 3 targeting Android SDK 36 (minSdk 24).

```bash
./gradlew assembleDebug
```

## License

Licensed under GPL-2.0. See [LICENSE](LICENSE).