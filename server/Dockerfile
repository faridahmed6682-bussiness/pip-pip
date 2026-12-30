FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    SINGLE_PORT=true \
    BRIDGE_HOST=0.0.0.0 \
    BRIDGE_WS_PATH=/ws \
    MCP_TRANSPORT=streamable-http

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY pippip_mcp_bridge.py .

# Render injects $PORT automatically (default 10000).
CMD ["python3", "pippip_mcp_bridge.py"]
