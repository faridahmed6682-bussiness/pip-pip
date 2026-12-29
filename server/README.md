# Pip Pip FastMCP Bridge Starter Server

Run this server on your own VPS/home server to pair **Pip Pip Android** with **Muse** (or any MCP client).

## 1. Install dependencies

```bash
cd server
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
```

## 2. Configure pairing token

1. In **Pip Pip**, open `chrome://mcp-bridge` (Settings → Remote MCP Bridge Control).
2. Tap the **copy** icon next to the pairing token.
3. Export it in your shell (never commit tokens to Git):

```bash
export PIP_PIP_BRIDGE_TOKEN="<PASTE_COPIED_TOKEN_HERE>"
# Optional: protect the MCP HTTP endpoint if exposed to remote Muse clients
export MCP_AUTH_TOKEN="$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')"
```

## 3. Start the server

```bash
python3 pippip_mcp_bridge.py
```

Default local listeners:
- Android WebSocket bridge: `ws://127.0.0.1:8765/mcp` (requires `Authorization: Bearer $PIP_PIP_BRIDGE_TOKEN`)
- FastMCP endpoint for Muse: `http://127.0.0.1:8000/mcp` (Streamable HTTP; optional `Authorization: Bearer $MCP_AUTH_TOKEN`)

## 4. Enable `wss://` TLS for Pip Pip

Pip Pip enforces `wss://` for remote servers. Put a reverse proxy in front:

**Caddyfile example:**
```caddy
bridge.mydomain.com {
    reverse_proxy /mcp 127.0.0.1:8765
}
```

Then enter `wss://bridge.mydomain.com/mcp` in Pip Pip (`chrome://mcp-bridge`) and tap **Connect**.

## Exposed MCP tools

`ping`, `get_active_tab`, `list_tabs`, `snapshot`, `read_page`, `extract_tables`, `capture_screenshot`, `open_url`, `click_element`, `type_text`, `select_option`, `press_key`, `scroll`.

Write actions and screenshots remain approval-gated on your phone, and `{{VAULT:...}}` secrets stay strictly on-device.
