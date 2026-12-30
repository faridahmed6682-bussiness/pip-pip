# Pip Pip FastMCP Bridge Server (Render & VPS Ready)

Connects **Pip Pip Android** to **Muse** (or any MCP client) over TLS using a **single public URL** on Render's free tier (or dual-port on a VPS).

## Deploy on Render (1 Service, Free Tier)

1. Push this repo to GitHub.
2. In [Render Dashboard](https://dashboard.render.com/), click **New → Web Service** and select your repo.
   - **Root Directory:** `server`
   - **Runtime:** `Docker` (auto-detects `server/Dockerfile`)
   - **Instance Type:** `Free`
   - **Health Check Path:** `/health`
   - *(Or use **New → Blueprint** pointing to `server/render.yaml`.)*
3. Add **Environment Variables** in Render:
   - `PIP_PIP_BRIDGE_TOKEN` = copy from Pip Pip (`chrome://mcp-bridge`)
   - `MCP_AUTH_TOKEN` = generate a strong secret (`python3 -c 'import secrets; print(secrets.token_urlsafe(32))'`)
4. Deploy! Render gives you one public URL, e.g. `https://pip-pip-mcp-bridge.onrender.com`:
   - **Wake-up / Health:** `https://pip-pip-mcp-bridge.onrender.com/health`
   - **Pip Pip Android (`chrome://mcp-bridge`):** `wss://pip-pip-mcp-bridge.onrender.com/ws`
   - **Muse Custom Connector:** `https://pip-pip-mcp-bridge.onrender.com/mcp` (Bearer `MCP_AUTH_TOKEN`)

### Automatic Render Wake-Up on App Launch

Free Render instances sleep after ~15 minutes of inactivity. Pip Pip has **Auto-wake server on launch** enabled by default in `chrome://mcp-bridge`:
- As soon as you open Pip Pip (or bring it back to the foreground), it silently pings `GET https://<your-app>.onrender.com/health` in the background (no pairing token sent to `/health`).
- Once Render responds `200 OK`, Pip Pip automatically connects the `wss://.../ws` bridge!

## Run Locally (Dual-Port VPS Mode)

```bash
cd server
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
export SINGLE_PORT=false
export PIP_PIP_BRIDGE_TOKEN="<PASTE_COPIED_TOKEN_HERE>"
export MCP_AUTH_TOKEN="<YOUR_MCP_SECRET>"
python3 pippip_mcp_bridge.py
```

## Exposed MCP Tools

`ping`, `get_active_tab`, `list_tabs`, `snapshot`, `read_page`, `extract_tables`, `capture_screenshot`, `open_url`, `click_element`, `type_text`, `select_option`, `press_key`, `scroll`.

Write actions and screenshots remain approval-gated on your phone, and `{{VAULT:...}}` secrets stay strictly on-device.
