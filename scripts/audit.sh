#!/usr/bin/env bash
set -euo pipefail

echo "=== Pip Pip Pre-Push Audit ==="
FAIL=0

fail() {
  echo "::error::$1"
  echo "AUDIT FAIL: $1"
  FAIL=1
}

# 1. Verify package name com.farid.pippip and app name Pip Pip
grep -q 'applicationId = "com.farid.pippip"' app/build.gradle.kts || fail "applicationId is not com.farid.pippip"
grep -q '<string name="app_name">Pip Pip</string>' app/src/main/res/values/strings.xml || fail "app_name is not Pip Pip"

# 2. Verify arm64-only ABI filter
grep -q 'abiFilters += "arm64-v8a"' app/build.gradle.kts || fail "Missing arm64-v8a ABI filter"

# 3. Verify GPL LICENSE exists
test -f LICENSE || fail "LICENSE file is missing"

# 4. Verify bundled MV3 extension manifest is valid JSON and manifest_version == 3
python3 - <<'PY' || fail "Bundled MV3 manifest.json invalid"
import json
with open("app/src/main/assets/extensions/pip_pip_agent/manifest.json", "r", encoding="utf-8") as f:
    m = json.load(f)
assert m.get("manifest_version") == 3, "manifest_version must be 3"
assert "Pip Pip Agent" in m.get("name", ""), "extension name must be Pip Pip Agent"
PY

# 5. Scan app source & assets for leaked API keys (Gemini, Groq, OpenRouter)
if grep -rnIE '(AIza[0-9A-Za-z_-]{30,}|gsk_[0-9A-Za-z]{20,}|sk-or-v1-[0-9A-Za-z]{20,}|sk-[A-Za-z0-9]{32,})' app/src; then
  fail "Potential hardcoded API key detected inside app/src!"
fi

# 6. Verify BYOK API keys are stored encrypted via Android Keystore (AES/GCM)
grep -q 'AndroidKeyStore' app/src/main/java/com/example/agent/AgentKeyVault.kt || fail "AgentKeyVault must use AndroidKeyStore"
grep -q 'AES/GCM/NoPadding' app/src/main/java/com/example/agent/AgentKeyVault.kt || fail "AgentKeyVault must encrypt keys using AES/GCM/NoPadding"

# 7. Verify safety guard constants exist (25 steps max)
grep -q 'const val MAX_AGENT_STEPS = 25' app/src/main/java/com/example/agent/AgentSafetyGuard.kt || fail "MAX_AGENT_STEPS must be 25"

# 8. Verify no stale Munsi Browser branding remains in app/src/main
if grep -rn 'Munsi Browser' app/src/main; then
  fail "Stale 'Munsi Browser' string found in app/src/main"
fi

# 9. Verify default search engine is Google with DuckDuckGo and Bing choices
grep -q 'val searchEngine: SearchEngine = SearchEngine.GOOGLE' app/src/main/java/com/example/data/BrowserModels.kt || fail "Default searchEngine must be SearchEngine.GOOGLE"
grep -q 'DUCKDUCKGO(' app/src/main/java/com/example/data/BrowserModels.kt || fail "Missing DuckDuckGo search engine option"
grep -q 'BING(' app/src/main/java/com/example/data/BrowserModels.kt || fail "Missing Bing search engine option"

if [ "$FAIL" -ne 0 ]; then
  echo "=== Audit FAILED ==="
  exit 1
fi

echo "=== Audit PASSED ==="
