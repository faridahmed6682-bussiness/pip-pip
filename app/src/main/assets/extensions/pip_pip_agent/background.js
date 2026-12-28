// Pip Pip Agent MV3 Background Service Worker
// No API keys or server URLs are stored in this extension.
const MAX_STEPS = 25;
let stopRequested = false;

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (msg?.type === "PIP_PIP_STOP") {
    stopRequested = true;
    sendResponse({ ok: true, stopped: true });
    return true;
  }
  if (msg?.type === "PIP_PIP_RESET") {
    stopRequested = false;
    sendResponse({ ok: true, maxSteps: MAX_STEPS });
    return true;
  }
  if (msg?.type === "PIP_PIP_STATUS") {
    sendResponse({ ok: true, stopRequested, maxSteps: MAX_STEPS });
    return true;
  }
  return false;
});
