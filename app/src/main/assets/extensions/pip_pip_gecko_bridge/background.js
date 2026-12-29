(function () {
  // Per-tab registry of connected frame ports so cross-origin iframes can collaborate
  // securely via WebExtension isolated worlds without exposing anything to page JS.
  // Map<tabKey, Map<frameId, { port, frameUrl }>>
  const tabs = new Map();

  function getTabKey(sender) {
    if (sender && sender.tab && typeof sender.tab.id === "number" && sender.tab.id >= 0) {
      return "tab_" + sender.tab.id;
    }
    return "tab_default";
  }

  function getFrameId(sender) {
    if (sender && typeof sender.frameId === "number") {
      return sender.frameId;
    }
    return 0;
  }

  browser.runtime.onConnect.addListener((port) => {
    if (!port || port.name !== "pippip-frame") return;
    const tabKey = getTabKey(port.sender);
    const frameId = getFrameId(port.sender);

    let frameMap = tabs.get(tabKey);
    if (!frameMap) {
      frameMap = new Map();
      tabs.set(tabKey, frameMap);
    }
    frameMap.set(frameId, {
      port,
      frameUrl: (port.sender && port.sender.url) || ""
    });

    port.onMessage.addListener((msg) => {
      if (!msg || typeof msg !== "object") return;
      const map = tabs.get(tabKey);
      if (!map) return;

      if (msg.type === "query_subframes") {
        // Only top frame (frameId === 0) queries connected child frames (frameId > 0)
        if (frameId !== 0) return;
        const relayId = msg.relayId;
        const targets = [];
        for (const [fId, entry] of map.entries()) {
          if (fId > 0 && entry && entry.port) {
            targets.push({ fId, port: entry.port, frameUrl: entry.frameUrl });
          }
        }
        if (targets.length === 0) {
          try {
            port.postMessage({ type: "subframes_result", relayId, frames: [] });
          } catch (_) {}
          return;
        }

        const results = [];
        let pending = targets.length;
        let finished = false;
        const finishAll = () => {
          if (finished) return;
          finished = true;
          try {
            port.postMessage({ type: "subframes_result", relayId, frames: results });
          } catch (_) {}
        };
        const timer = setTimeout(finishAll, 450);

        for (const t of targets) {
          const subReqId = relayId + "_f_" + t.fId;
          const onSubResp = (subMsg) => {
            if (!subMsg || subMsg.type !== "frame_response" || subMsg.subReqId !== subReqId) {
              return;
            }
            try { t.port.onMessage.removeListener(onSubResp); } catch (_) {}
            results.push({
              frameId: t.fId,
              frameUrl: t.frameUrl,
              payload: subMsg.payload || null
            });
            pending--;
            if (pending <= 0) {
              clearTimeout(timer);
              finishAll();
            }
          };
          try {
            t.port.onMessage.addListener(onSubResp);
            t.port.postMessage({
              type: "frame_request",
              subReqId,
              command: msg.command
            });
          } catch (_) {
            pending--;
            if (pending <= 0) {
              clearTimeout(timer);
              finishAll();
            }
          }
        }
      } else if (msg.type === "relay_to_frame") {
        if (frameId !== 0) return;
        const targetFrameId = Number(msg.targetFrameId);
        const relayId = msg.relayId;
        const targetEntry = map.get(targetFrameId);
        if (!targetEntry || !targetEntry.port) {
          try {
            port.postMessage({
              type: "frame_relay_result",
              relayId,
              payload: { status: "NOT_FOUND" }
            });
          } catch (_) {}
          return;
        }
        const subReqId = relayId + "_single_" + targetFrameId;
        let settled = false;
        const timer = setTimeout(() => {
          if (settled) return;
          settled = true;
          try { targetEntry.port.onMessage.removeListener(onSingleResp); } catch (_) {}
          try {
            port.postMessage({
              type: "frame_relay_result",
              relayId,
              payload: { status: "NOT_FOUND" }
            });
          } catch (_) {}
        }, 2500);

        const onSingleResp = (subMsg) => {
          if (!subMsg || subMsg.type !== "frame_response" || subMsg.subReqId !== subReqId) {
            return;
          }
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          try { targetEntry.port.onMessage.removeListener(onSingleResp); } catch (_) {}
          try {
            port.postMessage({
              type: "frame_relay_result",
              relayId,
              payload: subMsg.payload || { status: "NOT_FOUND" }
            });
          } catch (_) {}
        };

        try {
          targetEntry.port.onMessage.addListener(onSingleResp);
          targetEntry.port.postMessage({
            type: "frame_request",
            subReqId,
            command: msg.command
          });
        } catch (_) {
          clearTimeout(timer);
          try {
            port.postMessage({
              type: "frame_relay_result",
              relayId,
              payload: { status: "NOT_FOUND" }
            });
          } catch (__) {}
        }
      }
    });

    port.onDisconnect.addListener(() => {
      const map = tabs.get(tabKey);
      if (map) {
        const cur = map.get(frameId);
        if (cur && cur.port === port) {
          map.delete(frameId);
        }
        if (map.size === 0) {
          tabs.delete(tabKey);
        }
      }
    });
  });
})();
