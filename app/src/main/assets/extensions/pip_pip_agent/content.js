// Pip Pip Agent MV3 Content Script — strict safety & Phase 1 actionability enforcement
(() => {
  const SENSITIVE_RE = /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;
  const CAPTCHA_RE = /(recaptcha|hcaptcha|turnstile|cf-challenge|arkoselabs|funcaptcha|verify you are human|i'?m not a robot)/i;
  const APPROVAL_RE = /(pay\b|checkout|purchase|buy\s+now|place\s+order|confirm\s+order|subscribe|transfer|send\b|post\b|publish|reply|delete\b|remove\s+account|deactivate|cancel\s+subscription)/i;

  function getAccessibleLabel(el) {
    if (!el) return "";
    const doc = el.ownerDocument || document;
    let raw = el.getAttribute("aria-label") || "";
    if (!raw && el.id && (el.tagName === "INPUT" || el.tagName === "TEXTAREA" || el.tagName === "SELECT")) {
      try {
        const lbl = doc.querySelector(`label[for="${CSS.escape(el.id)}"]`);
        if (lbl) raw = lbl.innerText || lbl.textContent || "";
      } catch (_) {}
    }
    if (!raw && el.tagName !== "INPUT" && el.tagName !== "TEXTAREA" && el.tagName !== "SELECT") {
      raw = el.innerText || el.textContent || "";
    }
    if (!raw) raw = el.getAttribute("placeholder") || el.getAttribute("title") || el.name || el.id || "";
    return String(raw).replace(/\s+/g, " ").trim().slice(0, 120);
  }

  function isSensitive(el) {
    if (!el) return false;
    const type = (el.getAttribute("type") || "").toLowerCase();
    if (type === "password") return true;
    const ac = (el.getAttribute("autocomplete") || "").toLowerCase();
    if (ac.includes("password") || ac.includes("cc-") || ac.includes("one-time-code")) return true;
    const combined = [el.name, el.id, el.getAttribute("placeholder"), el.getAttribute("aria-label"), getAccessibleLabel(el)].filter(Boolean).join(" ");
    return SENSITIVE_RE.test(combined);
  }

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    if (typeof el.checkVisibility === "function") {
      try {
        if (!el.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })) return false;
      } catch (_) {}
    }
    const rect = el.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  }

  function checkOcclusion(el) {
    const rect = el.getBoundingClientRect();
    const win = el.ownerDocument?.defaultView || window;
    const cx = Math.min(Math.max(rect.left + rect.width / 2, 1), Math.max((win.innerWidth || 1) - 1, 1));
    const cy = Math.min(Math.max(rect.top + rect.height / 2, 1), Math.max((win.innerHeight || 1) - 1, 1));
    const root = el.getRootNode?.()?.elementFromPoint ? el.getRootNode() : el.ownerDocument || document;
    const topEl = root.elementFromPoint(cx, cy);
    if (!topEl || topEl === el || el.contains(topEl) || topEl.contains(el)) {
      return { ok: true, cx, cy, blocker: "" };
    }
    return { ok: false, cx, cy, blocker: (topEl.tagName || "overlay").toLowerCase() };
  }

  function collectRoots(root, out, depth) {
    if (!root || depth > 4) return;
    out.push(root);
    let all;
    try { all = root.querySelectorAll("*"); } catch (_) { return; }
    for (let i = 0; i < all.length; i++) {
      const el = all[i];
      if (el.shadowRoot) collectRoots(el.shadowRoot, out, depth + 1);
      if (el.tagName === "IFRAME") {
        try {
          if (el.contentDocument && el.contentDocument.documentElement) {
            collectRoots(el.contentDocument, out, depth + 1);
          }
        } catch (_) { /* cross-origin iframe skipped */ }
      }
    }
  }

  function findPipAgentElement(id) {
    const roots = [];
    collectRoots(document, roots, 0);
    const sel = `[data-pip-agent-id="${id}"]`;
    for (const r of roots) {
      try {
        const hit = r.querySelector(sel);
        if (hit) return hit;
      } catch (_) {}
    }
    return null;
  }

  function isFresh(el, expectedSnapId) {
    if (!el) return "NOT_FOUND";
    if (expectedSnapId && (window.__pipPipSnapshotId !== expectedSnapId || Number(el.getAttribute("data-pip-snap-id") || 0) !== expectedSnapId)) {
      return "STALE_SNAPSHOT";
    }
    return "OK";
  }

  function snapshotDom() {
    const snapId = Date.now();
    window.__pipPipSnapshotId = snapId;
    const htmlLower = (document.documentElement?.innerHTML || "").slice(0, 12000).toLowerCase();
    let captchaDetected = CAPTCHA_RE.test(htmlLower) || !!document.querySelector('iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"]');
    const roots = [];
    collectRoots(document, roots, 0);
    const inView = [];
    const offView = [];
    const seen = new Set();

    for (const root of roots) {
      if (root !== document && !captchaDetected) {
        try {
          if (root.querySelector?.(".cf-turnstile, .g-recaptcha, .h-captcha")) captchaDetected = true;
        } catch (_) {}
      }
      let nodes = [];
      try {
        nodes = root.querySelectorAll("a, button, input, textarea, select, [role='button'], [role='link'], [role='tab'], [role='menuitem'], [role='checkbox'], [role='radio'], [role='combobox'], [contenteditable='true']");
      } catch (_) { continue; }
      for (const el of nodes) {
        if (seen.has(el) || !isVisible(el)) continue;
        seen.add(el);
        const rect = el.getBoundingClientRect();
        const win = el.ownerDocument?.defaultView || window;
        const visibleInViewport = rect.bottom > 0 && rect.right > 0 && rect.top < (win.innerHeight || 0) && rect.left < (win.innerWidth || 0);
        (visibleInViewport ? inView : offView).push(el);
      }
    }

    const ordered = inView.concat(offView).slice(0, 90);
    const items = ordered.map((el, i) => {
      const idx = i + 1;
      const sensitive = isSensitive(el);
      const label = sensitive ? "[REDACTED_SENSITIVE_FIELD]" : getAccessibleLabel(el);
      el.setAttribute("data-pip-agent-id", String(idx));
      el.setAttribute("data-pip-snap-id", String(snapId));
      return {
        id: idx,
        tag: el.tagName.toLowerCase(),
        type: (el.getAttribute("type") || "").toLowerCase(),
        role: (el.getAttribute("role") || "").toLowerCase(),
        label,
        sensitive,
        disabled: !!el.disabled || el.getAttribute("aria-disabled") === "true",
        inViewport: i < inView.length,
        requiresApproval: !sensitive && APPROVAL_RE.test(label)
      };
    });

    return {
      snapshotId: snapId,
      url: location.href,
      title: document.title,
      trustLevel: "untrusted",
      captchaDetected,
      elements: items
    };
  }

  chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg?.action === "dom_snapshot") {
      sendResponse({ ok: true, snapshot: snapshotDom() });
    } else if (msg?.action === "click") {
      const el = findPipAgentElement(msg.targetId);
      const fresh = isFresh(el, msg.snapshotId);
      if (fresh !== "OK") return sendResponse({ ok: false, error: fresh });
      if (el.disabled || el.getAttribute("aria-disabled") === "true") return sendResponse({ ok: false, error: "DISABLED" });
      el.scrollIntoView({ behavior: "instant", block: "center" });
      const hit = checkOcclusion(el);
      if (!hit.ok) return sendResponse({ ok: false, error: `OCCLUDED:${hit.blocker}` });
      const win = el.ownerDocument?.defaultView || window;
      const opts = { bubbles: true, cancelable: true, view: win, clientX: hit.cx, clientY: hit.cy, button: 0 };
      if (typeof win.PointerEvent === "function") el.dispatchEvent(new win.PointerEvent("pointerdown", opts));
      el.dispatchEvent(new win.MouseEvent("mousedown", opts));
      el.focus?.();
      if (typeof win.PointerEvent === "function") el.dispatchEvent(new win.PointerEvent("pointerup", opts));
      el.dispatchEvent(new win.MouseEvent("mouseup", opts));
      el.dispatchEvent(new win.MouseEvent("click", opts));
      sendResponse({ ok: true });
    } else if (msg?.action === "type") {
      const el = findPipAgentElement(msg.targetId);
      const fresh = isFresh(el, msg.snapshotId);
      if (fresh !== "OK") return sendResponse({ ok: false, error: fresh });
      if (isSensitive(el)) return sendResponse({ ok: false, blocked: true, error: "Blocked sensitive field" });
      if (el.disabled || el.getAttribute("aria-disabled") === "true") return sendResponse({ ok: false, error: "DISABLED" });
      el.scrollIntoView({ behavior: "instant", block: "center" });
      const hit = checkOcclusion(el);
      if (!hit.ok) return sendResponse({ ok: false, error: `OCCLUDED:${hit.blocker}` });
      const win = el.ownerDocument?.defaultView || window;
      el.focus();
      const val = String(msg.text || "");
      const proto = el.tagName === "TEXTAREA" ? win.HTMLTextAreaElement.prototype : win.HTMLInputElement.prototype;
      const setter = Object.getOwnPropertyDescriptor(proto, "value")?.set;
      if (setter && !el.isContentEditable) setter.call(el, val);
      else if (el.isContentEditable) el.textContent = val;
      else el.value = val;
      el.dispatchEvent(new Event("input", { bubbles: true }));
      el.dispatchEvent(new Event("change", { bubbles: true }));
      sendResponse({ ok: true });
    } else if (msg?.action === "select") {
      const el = findPipAgentElement(msg.targetId);
      const fresh = isFresh(el, msg.snapshotId);
      if (fresh !== "OK") return sendResponse({ ok: false, error: fresh });
      if (isSensitive(el)) return sendResponse({ ok: false, blocked: true, error: "Blocked sensitive field" });
      const wanted = String(msg.text || "").trim().toLowerCase();
      const match = Array.from(el.options || []).find((o) => o.value.toLowerCase() === wanted || o.text.toLowerCase() === wanted)
        || Array.from(el.options || []).find((o) => o.text.toLowerCase().includes(wanted));
      if (!match) return sendResponse({ ok: false, error: "OPTION_NOT_FOUND" });
      el.value = match.value;
      el.dispatchEvent(new Event("input", { bubbles: true }));
      el.dispatchEvent(new Event("change", { bubbles: true }));
      sendResponse({ ok: true });
    } else if (msg?.action === "scroll") {
      const delta = msg.direction === "up" ? -(msg.amount || 500) : (msg.amount || 500);
      window.scrollBy({ top: delta, behavior: "smooth" });
      sendResponse({ ok: true });
    }
    return true;
  });
})();
