#!/usr/bin/env python3
"""
Pip Pip Android <-> FastMCP Bridge Server (Render single-port & VPS dual-port ready).

Single-port mode (default on Render when PORT is set, or SINGLE_PORT=true):
  GET  /health   Public lightweight liveness endpoint (used by Render & app auto-wake).
  GET  /         Public minimal status JSON.
  WS   /ws       Android WebSocket bridge (requires Authorization: Bearer $PIP_PIP_BRIDGE_TOKEN).
  HTTP /mcp      FastMCP Streamable HTTP endpoint for Muse (optional $MCP_AUTH_TOKEN).

Dual-port mode (when SINGLE_PORT=false and PORT is unset):
  WebSocket listener on BRIDGE_HOST:BRIDGE_WS_PORT (path BRIDGE_WS_PATH, default /mcp)
  FastMCP listener on MCP_HOST:MCP_PORT.

Environment variables (NEVER hardcode secrets):
  PIP_PIP_BRIDGE_TOKEN   Required. Pairing token copied from Pip Pip -> chrome://mcp-bridge.
  MCP_AUTH_TOKEN         Optional (strongly recommended on Render). Bearer token for Muse /mcp.
  PORT                   Provided automatically by Render / Railway / Fly.io.
  SINGLE_PORT            Optional. Auto-enabled when PORT is set; override with true/false.
  BRIDGE_WS_PATH         Optional. WebSocket path (default: /ws in single-port, /mcp in dual-port).
  MCP_TRANSPORT          Optional. streamable-http | sse | stdio (default: streamable-http).
  TOOL_TIMEOUT_SECONDS   Optional. Per-tool RPC timeout (default: 95, allows user approval prompt).
"""

from __future__ import annotations

import asyncio
import base64
import binascii
import hmac
import json
import logging
import os
import sys
import time
import urllib.parse
from collections import deque
from dataclasses import dataclass, field
from typing import Any

from mcp.server.fastmcp import FastMCP, Image

logging.basicConfig(
    level=os.getenv("LOG_LEVEL", "INFO").upper(),
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)
logger = logging.getLogger("pippip-mcp-bridge")

MAX_PAYLOAD_BYTES = 4 * 1024 * 1024  # Matches McpWebSocketTransport.MAX_FRAME_BYTES
MAX_PROMPT_BODY_BYTES = 16 * 1024
MAX_PROMPT_CHARS = 2000
MAX_PROMPT_QUEUE = 20
PING_TIMEOUT_SECONDS = 15.0
STALE_CONNECTION_SECONDS = 60.0
WATCHDOG_INTERVAL_SECONDS = 15.0
ALLOWED_KEYS = {"Enter", "Escape", "Tab", "Backspace", "ArrowDown", "ArrowUp"}
ALLOWED_KEYS_MAP = {k.lower(): k for k in ALLOWED_KEYS}
ALLOWED_SCROLL_DIRS = {"down", "up", "top", "bottom"}


def _require_env_token() -> str:
    token = os.getenv("PIP_PIP_BRIDGE_TOKEN", "").strip()
    if len(token) < 16:
        logger.error(
            "PIP_PIP_BRIDGE_TOKEN is missing or too short. "
            "Copy your pairing token from Pip Pip (chrome://mcp-bridge) and set it as an environment variable."
        )
        sys.exit(2)
    return token


def _extract_bearer_value(raw_header: str) -> str:
    if not raw_header.lower().startswith("bearer "):
        return ""
    return raw_header[7:].strip()


def _is_valid_http_url(raw_url: str) -> bool:
    try:
        parsed = urllib.parse.urlparse(raw_url.strip())
    except ValueError:
        return False
    return parsed.scheme in {"http", "https"} and bool(parsed.netloc)


def _is_single_port_mode() -> bool:
    raw = os.getenv("SINGLE_PORT", "").strip().lower()
    if raw in {"1", "true", "yes"}:
        return True
    if raw in {"0", "false", "no"}:
        return False
    return bool(os.getenv("PORT", "").strip())


def _env_int(name: str, default: int) -> int:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        return int(raw)
    except ValueError:
        logger.warning("Invalid integer for %s=%r; using default %d", name, raw, default)
        return default


def _env_float(name: str, default: float) -> float:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        val = float(raw)
        return val if val > 0 else default
    except ValueError:
        logger.warning("Invalid float for %s=%r; using default %.1f", name, raw, default)
        return default


class _AsyncSendAdapter:
    """Thin uniform sender interface over both websockets ServerConnection and ASGI WebSocket."""

    def __init__(self, send_text_fn: Any, close_fn: Any, label: str = "android") -> None:
        self._send_text_fn = send_text_fn
        self._close_fn = close_fn
        self.label = label
        self.connected_at = time.time()

    async def send(self, text: str) -> None:
        await self._send_text_fn(text)

    async def close(self, code: int = 1000, reason: str = "") -> None:
        await self._close_fn(code, reason)


@dataclass
class AndroidBridgeHub:
    """Tracks the paired Pip Pip Android WebSocket session and correlates JSON-RPC 2.0 calls."""

    expected_token: str
    expected_path: str
    timeout_seconds: float = 95.0
    _conn: _AsyncSendAdapter | None = None
    _next_id: int = 1
    _next_prompt_id: int = 1
    _pending: dict[int, tuple[asyncio.Future[dict[str, Any]], _AsyncSendAdapter]] = field(default_factory=dict)
    _prompt_queue: deque[dict[str, Any]] = field(default_factory=lambda: deque(maxlen=MAX_PROMPT_QUEUE))
    _lock: asyncio.Lock = field(default_factory=asyncio.Lock)
    _client_info: dict[str, Any] = field(default_factory=dict)
    _last_seen_at: float = 0.0

    @property
    def is_connected(self) -> bool:
        return self._conn is not None

    @property
    def last_seen_seconds_ago(self) -> float | None:
        if self._conn is None or self._last_seen_at <= 0:
            return None
        return round(max(0.0, time.time() - self._last_seen_at), 1)

    def is_authorized(self, auth_header: str) -> bool:
        presented = _extract_bearer_value(auth_header)
        return bool(presented) and hmac.compare_digest(presented, self.expected_token)

    def process_request(self, connection: Any, request: Any) -> Any:
        from websockets.datastructures import Headers
        from websockets.http11 import Response

        parsed_path = urllib.parse.urlsplit(request.path).path or "/"
        if parsed_path != self.expected_path:
            return Response(404, "Not Found", Headers(), b"Not Found\n")

        auth_header = request.headers.get("Authorization", "")
        if not self.is_authorized(auth_header):
            logger.warning("Rejected unauthorized WebSocket upgrade attempt on %s", parsed_path)
            return Response(401, "Unauthorized", Headers(), b"Unauthorized\n")

        return None

    async def register_connection(self, adapter: _AsyncSendAdapter) -> None:
        prev_age_s: float | None = None
        async with self._lock:
            old_conn = self._conn
            now = time.time()
            adapter.connected_at = now
            self._conn = adapter
            self._last_seen_at = now
            if old_conn is not None and old_conn is not adapter:
                prev_age_s = max(0.0, now - old_conn.connected_at)
                self._fail_pending_for(
                    old_conn,
                    "Pip Pip Android reconnected; please retry this tool call.",
                )
        if old_conn is not None and old_conn is not adapter:
            logger.info(
                "Replacing previous Pip Pip Android connection (%s, age=%.1fs)",
                old_conn.label,
                prev_age_s if prev_age_s is not None else 0.0,
            )
            try:
                await old_conn.close(1000, "Replaced by new paired connection")
            except Exception:
                pass
        logger.info("Pip Pip Android connected (%s)", adapter.label)

    async def unregister_connection(self, adapter: _AsyncSendAdapter) -> None:
        async with self._lock:
            # Always fail pending calls owned by this adapter even if a newer connection replaced it.
            self._fail_pending_for(adapter, "Pip Pip Android disconnected.")
            if self._conn is adapter:
                self._conn = None
                self._last_seen_at = 0.0

    async def _send_to_adapter(self, adapter: _AsyncSendAdapter, method: str, params: dict[str, Any]) -> bool:
        payload = {"jsonrpc": "2.0", "method": method, "params": params}
        try:
            await adapter.send(json.dumps(payload, separators=(",", ":")))
            return True
        except Exception as exc:
            logger.warning("Could not deliver %s to %s (%s); clearing dead socket", method, adapter.label, exc)
            await self.unregister_connection(adapter)
            return False

    async def check_stale_connection(self, max_idle_seconds: float = STALE_CONNECTION_SECONDS) -> bool:
        stale: _AsyncSendAdapter | None = None
        age = 0.0
        async with self._lock:
            if self._conn is not None and self._last_seen_at > 0:
                age = max(0.0, time.time() - self._last_seen_at)
                if age > max_idle_seconds:
                    stale = self._conn
        if stale is not None:
            logger.warning(
                "Closing stale Pip Pip Android connection (%s, idle=%.1fs > %.1fs)",
                stale.label,
                age,
                max_idle_seconds,
            )
            await self.unregister_connection(stale)
            try:
                await stale.close(1001, "Heartbeat timeout")
            except Exception:
                pass
            return True
        return False

    async def run_stale_watchdog(
        self,
        max_idle_seconds: float = STALE_CONNECTION_SECONDS,
        interval_seconds: float = WATCHDOG_INTERVAL_SECONDS,
    ) -> None:
        while True:
            await asyncio.sleep(interval_seconds)
            try:
                await self.check_stale_connection(max_idle_seconds=max_idle_seconds)
            except asyncio.CancelledError:
                raise
            except Exception as exc:
                logger.warning("Stale watchdog check error: %s", exc)

    async def handle_text_message(self, adapter: _AsyncSendAdapter, raw: str) -> None:
        if len(raw.encode("utf-8")) > MAX_PAYLOAD_BYTES:
            logger.warning("Dropping oversized frame from Android client")
            return
        try:
            msg = json.loads(raw)
        except json.JSONDecodeError:
            logger.warning("Received malformed JSON from Android bridge")
            return

        if not isinstance(msg, dict):
            return

        async with self._lock:
            if self._conn is adapter:
                self._last_seen_at = time.time()
        method = msg.get("method")

        if method == "bridge/hello":
            params = msg.get("params") or {}
            if isinstance(params, dict):
                self._client_info = {
                    "client": str(params.get("client", "pip-pip-android")),
                    "version": str(params.get("version", "unknown")),
                    "tools": list(params.get("tools", [])),
                }
                logger.info(
                    "Handshake complete: client=%s version=%s tools=%d",
                    self._client_info["client"],
                    self._client_info["version"],
                    len(self._client_info["tools"]),
                )
            return

        if method == "bridge/ping":
            params = msg.get("params")
            pong_params: dict[str, Any] = {}
            ts_val = params.get("ts") if isinstance(params, dict) else None
            if isinstance(ts_val, (int, float)) and not isinstance(ts_val, bool):
                pong_params["ts"] = ts_val
            await self._send_to_adapter(adapter, "bridge/pong", pong_params)
            return

        if method == "bridge/pong":
            return

        req_id = msg.get("id")
        if req_id is None:
            return
        try:
            key = int(req_id)
        except (TypeError, ValueError):
            return

        entry = self._pending.get(key)
        if entry is not None:
            fut, owner = entry
            if owner is not adapter:
                logger.warning(
                    "Ignoring tool response id=%s from non-owner connection (%s)",
                    key,
                    adapter.label,
                )
                return
            self._pending.pop(key, None)
            if not fut.done():
                fut.set_result(msg)

    async def handle_websockets_conn(self, conn: Any) -> None:
        import websockets

        adapter = _AsyncSendAdapter(
            send_text_fn=conn.send,
            close_fn=lambda code, reason: conn.close(code=code, reason=reason),
            label=str(getattr(conn, "remote_address", "android")),
        )
        await self.register_connection(adapter)
        try:
            async for raw in conn:
                if isinstance(raw, str):
                    await self.handle_text_message(adapter, raw)
        except websockets.ConnectionClosed as exc:
            logger.info("Pip Pip Android disconnected (code=%s)", exc.code)
        finally:
            await self.unregister_connection(adapter)

    async def handle_asgi_websocket(self, scope: dict[str, Any], receive: Any, send: Any) -> None:
        headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers", [])}
        if not self.is_authorized(headers.get("authorization", "")):
            logger.warning("Rejected unauthorized ASGI WebSocket upgrade on %s", scope.get("path", "/ws"))
            await send({"type": "websocket.close", "code": 4401})
            return

        await send({"type": "websocket.accept"})
        send_lock = asyncio.Lock()

        async def _send_text(text: str) -> None:
            async with send_lock:
                await send({"type": "websocket.send", "text": text})

        async def _close(code: int = 1000, reason: str = "") -> None:
            async with send_lock:
                try:
                    await send({"type": "websocket.close", "code": code, "reason": reason[:120]})
                except Exception:
                    pass

        client = scope.get("client")
        label = f"{client[0]}:{client[1]}" if isinstance(client, (list, tuple)) and len(client) >= 2 else "android"
        adapter = _AsyncSendAdapter(send_text_fn=_send_text, close_fn=_close, label=label)
        await self.register_connection(adapter)
        try:
            while True:
                event = await receive()
                etype = event.get("type")
                if etype == "websocket.disconnect":
                    logger.info("Pip Pip Android disconnected (%s)", label)
                    break
                if etype == "websocket.receive":
                    text = event.get("text")
                    if isinstance(text, str):
                        await self.handle_text_message(adapter, text)
        except Exception as exc:
            logger.info("Android WebSocket closed: %s", exc)
        finally:
            await self.unregister_connection(adapter)

    def _fail_all_pending(self, reason: str) -> None:
        for _, (fut, _) in list(self._pending.items()):
            if not fut.done():
                fut.set_exception(RuntimeError(reason))
        self._pending.clear()

    def _fail_pending_for(self, adapter: _AsyncSendAdapter, reason: str) -> None:
        stale_ids = [req_id for req_id, (_, owner) in self._pending.items() if owner is adapter]
        for req_id in stale_ids:
            entry = self._pending.pop(req_id, None)
            if entry is not None:
                fut, _ = entry
                if not fut.done():
                    fut.set_exception(RuntimeError(reason))

    async def notify_android(self, method: str, params: dict[str, Any]) -> None:
        async with self._lock:
            conn = self._conn
        if conn is None:
            return
        payload = {"jsonrpc": "2.0", "method": method, "params": params}
        try:
            await conn.send(json.dumps(payload, separators=(",", ":")))
        except Exception as exc:
            logger.warning("Could not deliver notification %s to Android (%s); clearing dead socket", method, exc)
            await self.unregister_connection(conn)

    async def enqueue_prompt(self, prompt: str, active_url: str = "", active_title: str = "") -> dict[str, Any]:
        clean_prompt = prompt.strip()[:MAX_PROMPT_CHARS]
        if not clean_prompt:
            raise ValueError("Prompt cannot be empty.")
        clean_url = active_url.strip()
        if clean_url and not _is_valid_http_url(clean_url):
            clean_url = ""
        clean_title = active_title.strip()[:120]
        async with self._lock:
            pid = f"p{self._next_prompt_id}"
            self._next_prompt_id += 1
            entry = {
                "id": pid,
                "prompt": clean_prompt,
                "activeUrl": clean_url,
                "activeTitle": clean_title,
                "status": "pending",
                "summary": "",
                "createdAt": int(time.time()),
            }
            self._prompt_queue.append(entry)
        return dict(entry)

    async def pop_next_prompt(self) -> dict[str, Any] | None:
        picked: dict[str, Any] | None = None
        async with self._lock:
            for item in self._prompt_queue:
                if item.get("status") == "pending":
                    item["status"] = "picked_up"
                    picked = dict(item)
                    break
        if picked is not None:
            await self.notify_android(
                "prompt/status",
                {
                    "id": picked["id"],
                    "status": "picked_up",
                    "summary": "Muse picked up your instruction.",
                },
            )
        return picked

    async def complete_prompt(self, prompt_id: str, summary: str) -> dict[str, Any] | None:
        target_id = prompt_id.strip()
        clean_summary = summary.strip()[:1500]
        updated: dict[str, Any] | None = None
        async with self._lock:
            for item in self._prompt_queue:
                if item.get("id") == target_id:
                    item["status"] = "completed"
                    item["summary"] = clean_summary
                    updated = dict(item)
                    break
        if updated is not None:
            await self.notify_android(
                "prompt/status",
                {
                    "id": updated["id"],
                    "status": "completed",
                    "summary": clean_summary or "Muse finished your instruction.",
                },
            )
        return updated

    def pending_prompt_count(self) -> int:
        return sum(1 for item in self._prompt_queue if item.get("status") == "pending")

    async def call_tool(
        self,
        tool_name: str,
        arguments: dict[str, Any] | None = None,
        timeout_override: float | None = None,
    ) -> dict[str, Any]:
        effective_timeout = (
            float(timeout_override)
            if timeout_override is not None and timeout_override > 0
            else self.timeout_seconds
        )
        async with self._lock:
            conn = self._conn
            if conn is None:
                raise RuntimeError(
                    "Pip Pip Android is offline. Open Pip Pip -> chrome://mcp-bridge and tap Connect."
                )
            req_id = self._next_id
            self._next_id += 1
            loop = asyncio.get_running_loop()
            fut: asyncio.Future[dict[str, Any]] = loop.create_future()
            self._pending[req_id] = (fut, conn)

        payload = {
            "jsonrpc": "2.0",
            "id": req_id,
            "method": "tools/call",
            "params": {
                "name": tool_name,
                "arguments": arguments or {},
            },
        }
        try:
            await conn.send(json.dumps(payload, separators=(",", ":")))
        except Exception as exc:
            self._pending.pop(req_id, None)
            await self.unregister_connection(conn)
            raise RuntimeError(
                f"Pip Pip Android connection lost while sending '{tool_name}'. Please retry once reconnected."
            ) from exc

        try:
            response = await asyncio.wait_for(fut, timeout=effective_timeout)
        except asyncio.TimeoutError as exc:
            self._pending.pop(req_id, None)
            raise RuntimeError(f"Tool '{tool_name}' timed out after {effective_timeout:.0f}s.") from exc
        except Exception:
            self._pending.pop(req_id, None)
            raise

        if "error" in response and isinstance(response["error"], dict):
            err = response["error"]
            code = err.get("code", -32000)
            message = err.get("message", "Unknown bridge error")
            raise RuntimeError(f"Pip Pip error ({code}): {message}")

        result = response.get("result")
        if isinstance(result, dict):
            return result
        return {"value": result}


def build_mcp_server(hub: AndroidBridgeHub, host: str, port: int) -> FastMCP:
    mcp = FastMCP("pip-pip-browser-bridge", host=host, port=port)

    @mcp.tool()
    async def ping() -> dict[str, Any]:
        """Check connectivity to the paired Pip Pip Android browser."""
        return await hub.call_tool("ping", timeout_override=PING_TIMEOUT_SECONDS)

    def _with_tab_id(args: dict[str, Any], tab_id: str) -> dict[str, Any]:
        clean = tab_id.strip()
        if clean:
            args["tabId"] = clean
        return args

    @mcp.tool()
    async def get_active_tab(tabId: str = "") -> dict[str, Any]:
        """Return URL, title, and loading state of the active main browser tab (or tabId)."""
        return await hub.call_tool("get_active_tab", _with_tab_id({}, tabId))

    @mcp.tool()
    async def list_tabs() -> dict[str, Any]:
        """List all open main browser tabs (excludes embedded Muse Web chat)."""
        return await hub.call_tool("list_tabs")

    @mcp.tool()
    async def snapshot(tabId: str = "") -> dict[str, Any]:
        """Capture compact interactive DOM element refs on the active tab or tabId."""
        return await hub.call_tool("snapshot", _with_tab_id({}, tabId))

    @mcp.tool()
    async def read_page(tabId: str = "") -> dict[str, Any]:
        """Extract clean readable text from the active tab or tabId (vault secrets masked on-device)."""
        return await hub.call_tool("read_page", _with_tab_id({}, tabId))

    @mcp.tool()
    async def extract_tables(tabId: str = "") -> dict[str, Any]:
        """Extract structured HTML tables from the active tab or tabId as CSV."""
        return await hub.call_tool("extract_tables", _with_tab_id({}, tabId))

    @mcp.tool()
    async def capture_screenshot(scale: float = 0.5, tabId: str = "") -> Image:
        """Capture a scaled JPEG screenshot of the active tab or tabId (approval-gated on device)."""
        safe_scale = max(0.25, min(0.85, float(scale)))
        result = await hub.call_tool("capture_screenshot", _with_tab_id({"scale": safe_scale}, tabId))
        data_b64 = str(result.get("dataBase64", "")).strip()
        if data_b64.startswith("data:") and "," in data_b64:
            data_b64 = data_b64.split(",", 1)[1].strip()
        if not data_b64:
            raise RuntimeError("Pip Pip returned an empty screenshot payload.")
        try:
            image_bytes = base64.b64decode(data_b64, validate=False)
        except (binascii.Error, ValueError) as exc:
            raise RuntimeError("Pip Pip returned an invalid screenshot encoding.") from exc
        return Image(data=image_bytes, format="jpeg")

    @mcp.tool()
    async def open_url(url: str, tabId: str = "") -> dict[str, Any]:
        """Navigate the active tab (or tabId) to an http:// or https:// URL (approval-gated on device)."""
        clean_url = url.strip()
        if not _is_valid_http_url(clean_url):
            raise ValueError("Only valid http:// and https:// URLs are allowed.")
        return await hub.call_tool("open_url", _with_tab_id({"url": clean_url}, tabId))

    @mcp.tool()
    async def open_new_tab(url: str = "", switchToTab: bool = True, isIncognito: bool = False) -> dict[str, Any]:
        """Open a new browser tab in Pip Pip (optional http/https URL, without losing the current tab)."""
        args: dict[str, Any] = {
            "switchToTab": bool(switchToTab),
            "isIncognito": bool(isIncognito),
        }
        clean_url = url.strip()
        if clean_url:
            if not _is_valid_http_url(clean_url):
                raise ValueError("Only valid http:// and https:// URLs are allowed.")
            args["url"] = clean_url
        return await hub.call_tool("open_new_tab", args)

    @mcp.tool()
    async def switch_tab(tabId: str) -> dict[str, Any]:
        """Switch the active main browser tab by tabId."""
        clean_id = tabId.strip()
        if not clean_id:
            raise ValueError("tabId is required.")
        return await hub.call_tool("switch_tab", {"tabId": clean_id})

    @mcp.tool()
    async def close_tab(tabId: str = "") -> dict[str, Any]:
        """Close a browser tab by tabId (or the active tab if omitted)."""
        return await hub.call_tool("close_tab", _with_tab_id({}, tabId))

    @mcp.tool()
    async def search_web(query: str, newTab: bool = False, tabId: str = "") -> dict[str, Any]:
        """Search the web using Pip Pip's configured search engine."""
        clean_query = query.strip()[:300]
        if not clean_query:
            raise ValueError("Search query cannot be empty.")
        args: dict[str, Any] = {"query": clean_query, "newTab": bool(newTab)}
        return await hub.call_tool("search_web", _with_tab_id(args, tabId))

    @mcp.tool()
    async def go_back(tabId: str = "") -> dict[str, Any]:
        """Navigate back in history on the active tab or tabId."""
        return await hub.call_tool("go_back", _with_tab_id({}, tabId))

    @mcp.tool()
    async def go_forward(tabId: str = "") -> dict[str, Any]:
        """Navigate forward in history on the active tab or tabId."""
        return await hub.call_tool("go_forward", _with_tab_id({}, tabId))

    @mcp.tool()
    async def reload(tabId: str = "") -> dict[str, Any]:
        """Reload the active tab or tabId."""
        return await hub.call_tool("reload", _with_tab_id({}, tabId))

    @mcp.tool()
    async def click_element(snapshotId: int, targetId: int, expectedLabel: str, tabId: str = "") -> dict[str, Any]:
        """Click an element referenced by a recent snapshot (approval-gated on device)."""
        return await hub.call_tool(
            "click_element",
            _with_tab_id(
                {
                    "snapshotId": int(snapshotId),
                    "targetId": int(targetId),
                    "expectedLabel": expectedLabel.strip(),
                },
                tabId,
            ),
        )

    @mcp.tool()
    async def type_text(snapshotId: int, targetId: int, text: str, expectedLabel: str, tabId: str = "") -> dict[str, Any]:
        """Type text or a {{VAULT:key}} token into a field (resolved locally on Android)."""
        return await hub.call_tool(
            "type_text",
            _with_tab_id(
                {
                    "snapshotId": int(snapshotId),
                    "targetId": int(targetId),
                    "text": text,
                    "expectedLabel": expectedLabel.strip(),
                },
                tabId,
            ),
        )

    @mcp.tool()
    async def select_option(snapshotId: int, targetId: int, value: str, expectedLabel: str, tabId: str = "") -> dict[str, Any]:
        """Select an option in a native <select> or custom combobox (approval-gated on device)."""
        return await hub.call_tool(
            "select_option",
            _with_tab_id(
                {
                    "snapshotId": int(snapshotId),
                    "targetId": int(targetId),
                    "value": value,
                    "expectedLabel": expectedLabel.strip(),
                },
                tabId,
            ),
        )

    @mcp.tool()
    async def press_key(key: str, tabId: str = "") -> dict[str, Any]:
        """Send a safe key (Enter, Escape, Tab, Backspace, ArrowDown, ArrowUp)."""
        clean_key = ALLOWED_KEYS_MAP.get(key.strip().lower())
        if clean_key is None:
            raise ValueError(f"Key must be one of: {', '.join(sorted(ALLOWED_KEYS))}")
        return await hub.call_tool("press_key", _with_tab_id({"key": clean_key}, tabId))

    @mcp.tool()
    async def scroll(direction: str = "down", tabId: str = "") -> dict[str, Any]:
        """Scroll the active page or tabId (down, up, top, bottom)."""
        clean_dir = direction.strip().lower()
        if clean_dir not in ALLOWED_SCROLL_DIRS:
            raise ValueError(f"Direction must be one of: {', '.join(sorted(ALLOWED_SCROLL_DIRS))}")
        return await hub.call_tool("scroll", _with_tab_id({"direction": clean_dir}, tabId))

    @mcp.tool()
    async def check_pending_prompt() -> dict[str, Any]:
        """Fetch the next instruction queued from the Pip Pip Agent Panel (if any)."""
        item = await hub.pop_next_prompt()
        if item is None:
            return {"hasPrompt": False, "pendingCount": 0}
        return {
            "hasPrompt": True,
            "prompt": item,
            "remainingPending": hub.pending_prompt_count(),
        }

    @mcp.tool()
    async def complete_pending_prompt(promptId: str, summary: str) -> dict[str, Any]:
        """Report completion summary back to the Pip Pip Agent Panel for a queued instruction."""
        updated = await hub.complete_prompt(promptId, summary)
        if updated is None:
            return {"ok": False, "error": "Prompt ID not found."}
        return {"ok": True, "id": updated["id"], "status": updated["status"]}

    return mcp


def _build_single_port_asgi_app(
    hub: AndroidBridgeHub,
    mcp_app: Any,
    ws_path: str,
    mcp_auth_token: str,
) -> Any:
    """
    Pure ASGI router exposing /health, /ws (Android), and FastMCP (/mcp or /sse) on a single port.
    Forwards ASGI lifespan straight to mcp_app so FastMCP's session manager initializes cleanly.
    """

    normalized_ws_path = ws_path.rstrip("/") or "/"

    async def _send_json(send: Any, status: int, body: dict[str, Any], head_only: bool = False) -> None:
        raw = json.dumps(body, separators=(",", ":")).encode("utf-8")
        await send(
            {
                "type": "http.response.start",
                "status": status,
                "headers": [
                    (b"content-type", b"application/json"),
                    (b"cache-control", b"no-store"),
                    (b"content-length", str(len(raw)).encode("ascii")),
                ],
            }
        )
        await send({"type": "http.response.body", "body": b"" if head_only else raw})

    async def _read_json_body(receive: Any, max_bytes: int = MAX_PROMPT_BODY_BYTES) -> dict[str, Any]:
        chunks: list[bytes] = []
        total = 0
        while True:
            event = await receive()
            if event.get("type") != "http.request":
                break
            chunk = event.get("body", b"") or b""
            total += len(chunk)
            if total > max_bytes:
                raise OverflowError("Request body too large.")
            chunks.append(chunk)
            if not event.get("more_body", False):
                break
        if not chunks:
            return {}
        parsed = json.loads(b"".join(chunks).decode("utf-8"))
        if not isinstance(parsed, dict):
            raise ValueError("JSON object expected.")
        return parsed

    async def app(scope: dict[str, Any], receive: Any, send: Any) -> None:
        stype = scope.get("type")
        if stype == "lifespan":
            await mcp_app(scope, receive, send)
            return

        path = (scope.get("path") or "/").rstrip("/") or "/"
        if stype == "websocket":
            if path == normalized_ws_path:
                await hub.handle_asgi_websocket(scope, receive, send)
                return
            await send({"type": "websocket.close", "code": 4404})
            return

        if stype == "http":
            method = str(scope.get("method", "GET")).upper()
            head_only = method == "HEAD"
            if path in {"/health", "/healthz", "/"}:
                await _send_json(
                    send,
                    200,
                    {
                        "service": "pip-pip-mcp-bridge",
                        "ok": True,
                        "androidConnected": hub.is_connected,
                        "lastSeenSecondsAgo": hub.last_seen_seconds_ago,
                        "pendingPrompts": hub.pending_prompt_count(),
                    },
                    head_only=head_only,
                )
                return

            if path == "/prompt":
                headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers", [])}
                if not hub.is_authorized(headers.get("authorization", "")):
                    await _send_json(send, 401, {"error": "Unauthorized"}, head_only=head_only)
                    return
                if method == "POST":
                    try:
                        payload = await _read_json_body(receive)
                        entry = await hub.enqueue_prompt(
                            prompt=str(payload.get("prompt", "")),
                            active_url=str(payload.get("activeUrl", "")),
                            active_title=str(payload.get("activeTitle", "")),
                        )
                    except OverflowError:
                        await _send_json(send, 413, {"error": "Payload too large."})
                        return
                    except (ValueError, UnicodeDecodeError, json.JSONDecodeError) as exc:
                        await _send_json(send, 400, {"error": str(exc)[:120]})
                        return
                    await _send_json(
                        send,
                        200,
                        {
                            "ok": True,
                            "id": entry["id"],
                            "status": entry["status"],
                            "pendingCount": hub.pending_prompt_count(),
                        },
                    )
                    return
                await _send_json(send, 405, {"error": "Method not allowed."}, head_only=head_only)
                return

            if path == normalized_ws_path:
                await _send_json(
                    send,
                    426,
                    {"error": "WebSocket upgrade required on this path."},
                    head_only=head_only,
                )
                return

            if mcp_auth_token:
                headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers", [])}
                presented = _extract_bearer_value(headers.get("authorization", ""))
                if not presented or not hmac.compare_digest(presented, mcp_auth_token):
                    await _send_json(send, 401, {"error": "Unauthorized"}, head_only=head_only)
                    return

            await mcp_app(scope, receive, send)
            return

    return app


def _wrap_with_bearer_auth(asgi_app: Any, expected_token: str) -> Any:
    async def middleware(scope: dict[str, Any], receive: Any, send: Any) -> None:
        if scope.get("type") == "http":
            headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers", [])}
            presented = _extract_bearer_value(headers.get("authorization", ""))
            if not presented or not hmac.compare_digest(presented, expected_token):
                await send(
                    {
                        "type": "http.response.start",
                        "status": 401,
                        "headers": [(b"content-type", b"text/plain")],
                    }
                )
                await send({"type": "http.response.body", "body": b"Unauthorized\n"})
                return
        await asgi_app(scope, receive, send)

    return middleware


async def run_all() -> None:
    token = _require_env_token()
    timeout_s = _env_float("TOOL_TIMEOUT_SECONDS", 95.0)
    transport = os.getenv("MCP_TRANSPORT", "streamable-http").strip().lower()
    mcp_auth = os.getenv("MCP_AUTH_TOKEN", "").strip()
    single_port = _is_single_port_mode()

    if single_port and transport != "stdio":
        import uvicorn

        port = _env_int("PORT", _env_int("MCP_PORT", 10000))
        host = os.getenv("BRIDGE_HOST", "0.0.0.0")
        ws_path = (os.getenv("BRIDGE_WS_PATH", "/ws").strip() or "/ws").rstrip("/") or "/ws"
        if not ws_path.startswith("/"):
            ws_path = "/" + ws_path
        reserved_mcp_paths = {"/mcp", "/sse", "/messages", "/health", "/healthz", "/prompt", "/"}
        if ws_path in reserved_mcp_paths:
            logger.warning("Single-port mode detected; moving Android WebSocket from %s to /ws to avoid conflict.", ws_path)
            ws_path = "/ws"

        hub = AndroidBridgeHub(expected_token=token, expected_path=ws_path, timeout_seconds=timeout_s)
        mcp = build_mcp_server(hub, host=host, port=port)
        if transport == "streamable-http":
            mcp_app = mcp.streamable_http_app()
        elif transport == "sse":
            mcp_app = mcp.sse_app()
        else:
            raise ValueError(f"Unsupported MCP_TRANSPORT: {transport}")
        combined_app = _build_single_port_asgi_app(
            hub=hub,
            mcp_app=mcp_app,
            ws_path=ws_path,
            mcp_auth_token=mcp_auth,
        )
        logger.info("Starting single-port Pip Pip MCP bridge on %s:%d", host, port)
        logger.info("  Health (wake-up): GET  /health")
        logger.info("  Android bridge:   WS   %s (Bearer PIP_PIP_BRIDGE_TOKEN)", ws_path)
        logger.info(
            "  FastMCP (Muse):   HTTP %s (%s)",
            "/mcp" if transport == "streamable-http" else "/sse",
            "Bearer MCP_AUTH_TOKEN enabled" if mcp_auth else "MCP_AUTH_TOKEN not set",
        )
        config = uvicorn.Config(
            combined_app,
            host=host,
            port=port,
            ws_max_size=MAX_PAYLOAD_BYTES,
            ws_ping_interval=None,
            ws_ping_timeout=None,
            log_level=os.getenv("LOG_LEVEL", "info").lower(),
        )
        watchdog_task = asyncio.create_task(hub.run_stale_watchdog())
        try:
            await uvicorn.Server(config).serve()
        finally:
            watchdog_task.cancel()
            try:
                await watchdog_task
            except asyncio.CancelledError:
                pass
        return

    # Dual-port mode (local dev / VPS behind Caddy or Nginx)
    from websockets.asyncio.server import serve

    ws_host = os.getenv("BRIDGE_HOST", "127.0.0.1")
    ws_port = _env_int("BRIDGE_WS_PORT", 8765)
    ws_path = (os.getenv("BRIDGE_WS_PATH", "/mcp").strip() or "/mcp").rstrip("/") or "/mcp"
    if not ws_path.startswith("/"):
        ws_path = "/" + ws_path
    mcp_host = os.getenv("MCP_HOST", "127.0.0.1")
    mcp_port = _env_int("MCP_PORT", 8000)

    hub = AndroidBridgeHub(expected_token=token, expected_path=ws_path, timeout_seconds=timeout_s)
    mcp = build_mcp_server(hub, host=mcp_host, port=mcp_port)

    watchdog_task = asyncio.create_task(hub.run_stale_watchdog())
    try:
        async with serve(
            hub.handle_websockets_conn,
            ws_host,
            ws_port,
            process_request=hub.process_request,
            max_size=MAX_PAYLOAD_BYTES,
            ping_interval=None,
            ping_timeout=None,
        ):
            logger.info("Android WebSocket bridge listening on ws://%s:%d%s", ws_host, ws_port, ws_path)
            if transport == "stdio":
                await mcp.run_stdio_async()
            elif transport in {"streamable-http", "sse"}:
                if mcp_auth:
                    import uvicorn

                    app = mcp.streamable_http_app() if transport == "streamable-http" else mcp.sse_app()
                    wrapped = _wrap_with_bearer_auth(app, mcp_auth)
                    config = uvicorn.Config(
                        wrapped,
                        host=mcp_host,
                        port=mcp_port,
                        log_level=os.getenv("LOG_LEVEL", "info").lower(),
                    )
                    logger.info("FastMCP (%s) protected with MCP_AUTH_TOKEN", transport)
                    await uvicorn.Server(config).serve()
                elif transport == "streamable-http":
                    await mcp.run_streamable_http_async()
                else:
                    await mcp.run_sse_async()
            else:
                raise ValueError(f"Unsupported MCP_TRANSPORT: {transport}")
    finally:
        watchdog_task.cancel()
        try:
            await watchdog_task
        except asyncio.CancelledError:
            pass


if __name__ == "__main__":
    try:
        asyncio.run(run_all())
    except KeyboardInterrupt:
        logger.info("Bridge stopped.")
