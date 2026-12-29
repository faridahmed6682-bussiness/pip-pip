#!/usr/bin/env python3
"""
Pip Pip Android <-> FastMCP Bridge Starter Server.

Connects your Pip Pip Android browser (via wss:// + Authorization: Bearer token)
to Muse or any MCP client (via FastMCP Streamable HTTP, SSE, or stdio).

Environment variables (NEVER hardcode secrets):
  PIP_PIP_BRIDGE_TOKEN   Required. Pairing token copied from Pip Pip -> Settings -> MCP Bridge.
  BRIDGE_HOST            Optional. Bind host for Android WebSocket (default: 127.0.0.1).
  BRIDGE_WS_PORT         Optional. Bind port for Android WebSocket (default: 8765).
  BRIDGE_WS_PATH         Optional. Allowed WebSocket path (default: /mcp).
  MCP_TRANSPORT          Optional. streamable-http | sse | stdio (default: streamable-http).
  MCP_HOST               Optional. Bind host for FastMCP HTTP/SSE (default: 127.0.0.1).
  MCP_PORT               Optional. Bind port for FastMCP HTTP/SSE (default: 8000).
  MCP_AUTH_TOKEN         Optional. If set, requires Authorization: Bearer <token> on HTTP/SSE.
  TOOL_TIMEOUT_SECONDS   Optional. Per-tool RPC timeout (default: 95, allows user approval prompt).
"""

from __future__ import annotations

import asyncio
import base64
import hmac
import json
import logging
import os
import sys
import urllib.parse
from dataclasses import dataclass, field
from typing import Any

from mcp.server.fastmcp import FastMCP, Image
import websockets
from websockets.asyncio.server import ServerConnection, serve
from websockets.datastructures import Headers
from websockets.http11 import Request, Response

logging.basicConfig(
    level=os.getenv("LOG_LEVEL", "INFO").upper(),
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)
logger = logging.getLogger("pippip-mcp-bridge")

MAX_PAYLOAD_BYTES = 4 * 1024 * 1024  # Matches McpWebSocketTransport.MAX_FRAME_BYTES
ALLOWED_KEYS = {"Enter", "Escape", "Tab", "Backspace", "ArrowDown", "ArrowUp"}
ALLOWED_SCROLL_DIRS = {"down", "up", "top", "bottom"}


def _require_env_token() -> str:
    token = os.getenv("PIP_PIP_BRIDGE_TOKEN", "").strip()
    if len(token) < 16:
        logger.error(
            "PIP_PIP_BRIDGE_TOKEN is missing or too short. "
            "Copy your pairing token from Pip Pip (chrome://mcp-bridge) and export it first."
        )
        sys.exit(2)
    return token


def _extract_bearer(headers: Headers) -> str:
    auth = headers.get("Authorization", "")
    if not auth.lower().startswith("bearer "):
        return ""
    return auth[7:].strip()


def _is_valid_http_url(raw_url: str) -> bool:
    try:
        parsed = urllib.parse.urlparse(raw_url.strip())
    except ValueError:
        return False
    return parsed.scheme in {"http", "https"} and bool(parsed.netloc)


@dataclass
class AndroidBridgeHub:
    """Tracks the paired Pip Pip Android WebSocket session and correlates JSON-RPC 2.0 calls."""

    expected_token: str
    expected_path: str
    timeout_seconds: float = 95.0
    _conn: ServerConnection | None = None
    _next_id: int = 1
    _pending: dict[int, asyncio.Future[dict[str, Any]]] = field(default_factory=dict)
    _lock: asyncio.Lock = field(default_factory=asyncio.Lock)
    _client_info: dict[str, Any] = field(default_factory=dict)

    @property
    def is_connected(self) -> bool:
        return self._conn is not None

    def process_request(self, connection: ServerConnection, request: Request) -> Response | None:
        # Strict path check so stray HTTP probes fail fast.
        parsed_path = urllib.parse.urlsplit(request.path).path or "/"
        if parsed_path != self.expected_path:
            return Response(404, "Not Found", Headers(), b"Not Found\n")

        # Constant-time Bearer token check; token is never logged or accepted via query string.
        presented = _extract_bearer(request.headers)
        if not presented or not hmac.compare_digest(presented, self.expected_token):
            logger.warning("Rejected unauthorized WebSocket upgrade attempt on %s", parsed_path)
            return Response(401, "Unauthorized", Headers(), b"Unauthorized\n")

        return None

    async def handle_connection(self, conn: ServerConnection) -> None:
        async with self._lock:
            old_conn = self._conn
            self._conn = conn
        if old_conn is not None and old_conn is not conn:
            logger.info("Replacing previous Pip Pip Android connection")
            await old_conn.close(code=1000, reason="Replaced by new paired connection")

        logger.info("Pip Pip Android connected from %s", conn.remote_address)
        try:
            async for raw in conn:
                if not isinstance(raw, str):
                    continue
                if len(raw.encode("utf-8")) > MAX_PAYLOAD_BYTES:
                    logger.warning("Dropping oversized frame from Android client")
                    continue
                await self._handle_message(raw)
        except websockets.ConnectionClosed as exc:
            logger.info("Pip Pip Android disconnected (code=%s)", exc.code)
        finally:
            async with self._lock:
                if self._conn is conn:
                    self._conn = None
                    self._fail_all_pending("Pip Pip Android disconnected.")

    async def _handle_message(self, raw: str) -> None:
        try:
            msg = json.loads(raw)
        except json.JSONDecodeError:
            logger.warning("Received malformed JSON from Android bridge")
            return

        if not isinstance(msg, dict):
            return

        # Handle bridge/hello notification sent by McpWebSocketTransport.onOpen()
        if msg.get("method") == "bridge/hello":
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

        req_id = msg.get("id")
        if req_id is None:
            return
        try:
            key = int(req_id)
        except (TypeError, ValueError):
            return

        fut = self._pending.pop(key, None)
        if fut is not None and not fut.done():
            fut.set_result(msg)

    def _fail_all_pending(self, reason: str) -> None:
        for _, fut in list(self._pending.items()):
            if not fut.done():
                fut.set_exception(RuntimeError(reason))
        self._pending.clear()

    async def call_tool(self, tool_name: str, arguments: dict[str, Any] | None = None) -> dict[str, Any]:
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
            self._pending[req_id] = fut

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
            response = await asyncio.wait_for(fut, timeout=self.timeout_seconds)
        except asyncio.TimeoutError as exc:
            self._pending.pop(req_id, None)
            raise RuntimeError(f"Tool '{tool_name}' timed out after {self.timeout_seconds:.0f}s.") from exc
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


def build_mcp_server(hub: AndroidBridgeHub) -> FastMCP:
    mcp_host = os.getenv("MCP_HOST", "127.0.0.1")
    mcp_port = int(os.getenv("MCP_PORT", "8000"))
    mcp = FastMCP("pip-pip-browser-bridge", host=mcp_host, port=mcp_port)

    @mcp.tool()
    async def ping() -> dict[str, Any]:
        """Check connectivity to the paired Pip Pip Android browser."""
        return await hub.call_tool("ping")

    @mcp.tool()
    async def get_active_tab() -> dict[str, Any]:
        """Return URL, title, and loading state of the active tab in Pip Pip."""
        return await hub.call_tool("get_active_tab")

    @mcp.tool()
    async def list_tabs() -> dict[str, Any]:
        """List all open tabs in Pip Pip."""
        return await hub.call_tool("list_tabs")

    @mcp.tool()
    async def snapshot() -> dict[str, Any]:
        """Capture compact interactive DOM element refs on the active page."""
        return await hub.call_tool("snapshot")

    @mcp.tool()
    async def read_page() -> dict[str, Any]:
        """Extract clean readable text from the active page (vault secrets masked on-device)."""
        return await hub.call_tool("read_page")

    @mcp.tool()
    async def extract_tables() -> dict[str, Any]:
        """Extract structured HTML tables from the active page as CSV."""
        return await hub.call_tool("extract_tables")

    @mcp.tool()
    async def capture_screenshot(scale: float = 0.5) -> Image:
        """Capture a scaled JPEG screenshot of the active tab (approval-gated on device)."""
        safe_scale = max(0.25, min(0.85, float(scale)))
        result = await hub.call_tool("capture_screenshot", {"scale": safe_scale})
        data_b64 = str(result.get("dataBase64", ""))
        if not data_b64:
            raise RuntimeError("Pip Pip returned an empty screenshot payload.")
        return Image(data=base64.b64decode(data_b64), format="jpeg")

    @mcp.tool()
    async def open_url(url: str) -> dict[str, Any]:
        """Navigate the active tab to an http:// or https:// URL (approval-gated on device)."""
        clean_url = url.strip()
        if not _is_valid_http_url(clean_url):
            raise ValueError("Only valid http:// and https:// URLs are allowed.")
        return await hub.call_tool("open_url", {"url": clean_url})

    @mcp.tool()
    async def click_element(snapshotId: int, targetId: int, expectedLabel: str) -> dict[str, Any]:
        """Click an element referenced by a recent snapshot (approval-gated on device)."""
        return await hub.call_tool(
            "click_element",
            {
                "snapshotId": int(snapshotId),
                "targetId": int(targetId),
                "expectedLabel": expectedLabel.strip(),
            },
        )

    @mcp.tool()
    async def type_text(snapshotId: int, targetId: int, text: str, expectedLabel: str) -> dict[str, Any]:
        """Type text or a {{VAULT:key}} token into a field (resolved locally on Android)."""
        return await hub.call_tool(
            "type_text",
            {
                "snapshotId": int(snapshotId),
                "targetId": int(targetId),
                "text": text,
                "expectedLabel": expectedLabel.strip(),
            },
        )

    @mcp.tool()
    async def select_option(snapshotId: int, targetId: int, value: str, expectedLabel: str) -> dict[str, Any]:
        """Select an option in a native <select> or custom combobox (approval-gated on device)."""
        return await hub.call_tool(
            "select_option",
            {
                "snapshotId": int(snapshotId),
                "targetId": int(targetId),
                "value": value,
                "expectedLabel": expectedLabel.strip(),
            },
        )

    @mcp.tool()
    async def press_key(key: str) -> dict[str, Any]:
        """Send a safe key (Enter, Escape, Tab, Backspace, ArrowDown, ArrowUp)."""
        clean_key = key.strip()
        if clean_key not in ALLOWED_KEYS:
            raise ValueError(f"Key must be one of: {', '.join(sorted(ALLOWED_KEYS))}")
        return await hub.call_tool("press_key", {"key": clean_key})

    @mcp.tool()
    async def scroll(direction: str = "down") -> dict[str, Any]:
        """Scroll the active page (down, up, top, bottom)."""
        clean_dir = direction.strip().lower()
        if clean_dir not in ALLOWED_SCROLL_DIRS:
            raise ValueError(f"Direction must be one of: {', '.join(sorted(ALLOWED_SCROLL_DIRS))}")
        return await hub.call_tool("scroll", {"direction": clean_dir})

    return mcp


def _wrap_with_bearer_auth(asgi_app: Any, expected_token: str) -> Any:
    """Optional Bearer auth middleware for HTTP/SSE MCP endpoint when exposed beyond localhost."""

    async def middleware(scope: dict[str, Any], receive: Any, send: Any) -> None:
        if scope.get("type") == "http":
            headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers", [])}
            auth = headers.get("authorization", "")
            presented = auth[7:].strip() if auth.lower().startswith("bearer ") else ""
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
    ws_host = os.getenv("BRIDGE_HOST", "127.0.0.1")
    ws_port = int(os.getenv("BRIDGE_WS_PORT", "8765"))
    ws_path = os.getenv("BRIDGE_WS_PATH", "/mcp").strip() or "/mcp"
    if not ws_path.startswith("/"):
        ws_path = "/" + ws_path
    timeout_s = float(os.getenv("TOOL_TIMEOUT_SECONDS", "95"))
    transport = os.getenv("MCP_TRANSPORT", "streamable-http").strip().lower()

    hub = AndroidBridgeHub(
        expected_token=token,
        expected_path=ws_path,
        timeout_seconds=timeout_s,
    )
    mcp = build_mcp_server(hub)

    async with serve(
        hub.handle_connection,
        ws_host,
        ws_port,
        process_request=hub.process_request,
        max_size=MAX_PAYLOAD_BYTES,
        ping_interval=25,
        ping_timeout=25,
    ):
        logger.info("Android WebSocket bridge listening on ws://%s:%d%s", ws_host, ws_port, ws_path)
        logger.info("Put your reverse proxy (Caddy/Nginx/Cloudflare Tunnel) in front for wss://")

        if transport == "stdio":
            await mcp.run_stdio_async()
        elif transport in {"streamable-http", "sse"}:
            mcp_auth = os.getenv("MCP_AUTH_TOKEN", "").strip()
            if mcp_auth:
                import uvicorn

                app = mcp.streamable_http_app() if transport == "streamable-http" else mcp.sse_app()
                wrapped = _wrap_with_bearer_auth(app, mcp_auth)
                config = uvicorn.Config(
                    wrapped,
                    host=os.getenv("MCP_HOST", "127.0.0.1"),
                    port=int(os.getenv("MCP_PORT", "8000")),
                    log_level=os.getenv("LOG_LEVEL", "info").lower(),
                )
                server = uvicorn.Server(config)
                logger.info("FastMCP (%s) protected with MCP_AUTH_TOKEN", transport)
                await server.serve()
            else:
                if transport == "streamable-http":
                    await mcp.run_streamable_http_async()
                else:
                    await mcp.run_sse_async()
        else:
            raise ValueError(f"Unsupported MCP_TRANSPORT: {transport}")


if __name__ == "__main__":
    try:
        asyncio.run(run_all())
    except KeyboardInterrupt:
        logger.info("Bridge stopped.")
