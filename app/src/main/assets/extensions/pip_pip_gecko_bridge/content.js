(function () {
  if (window.__pipPipBridgeInitialized) return;
  window.__pipPipBridgeInitialized = true;

  const NATIVE_APP = "pippip_bridge";
  const IS_TOP = window.self === window.top;
  const frameRouteMap = new Map();
  let bgPort = null;
  let relayCounter = 0;
  const pendingRelays = new Map();
  const SENSITIVE_RE =
    /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;
  const APPROVAL_RE =
    /(pay|purchase|checkout|buy\s*now|place\s*order|order\s*now|confirm\s*order|transfer|send\s*money|send\s*payment|withdraw|final\s*submit|submit\s*form|submit\s*application|apply\s*now|confirm\s*application|send\s*email|send\s*message|delete|remove\s*account|close\s*account|deactivate|sign\s*out|log\s*out|unsubscribe|আবেদন\s*জমা|পেমেন্ট|পরিশোধ|কিনুন|অর্ডার\s*করুন|টাকা\s*পাঠান|জমা\s*দিন|মুছে\s*ফেলুন|ডিলিট)/i;
  const CAPTCHA_VISIBLE_TEXT_RE =
    /(verify\s+you\s+are\s+human|i'?m\s+not\s+a\s+robot|complete\s+the\s+security\s+check|checking\s+your\s+browser|just\s+a\s+moment|prove\s+you\s+are\s+human|আপনি\s+মানুষ\s+কিনা)/i;

  function collectRoots(root, out, depth) {
    if (!root || depth > 4) return;
    out.push(root);
    let all;
    try {
      all = root.querySelectorAll("*");
    } catch (_) {
      return;
    }
    for (let i = 0; i < all.length; i++) {
      const el = all[i];
      if (el.shadowRoot) {
        collectRoots(el.shadowRoot, out, depth + 1);
      }
      if (el.tagName === "IFRAME") {
        try {
          const doc = el.contentDocument;
          if (doc && doc.documentElement) {
            collectRoots(doc, out, depth + 1);
          }
        } catch (_) {}
      }
    }
  }

  function findAgentElement(id) {
    const roots = [];
    collectRoots(document, roots, 0);
    const selector = '[data-pip-agent-id="' + String(id) + '"]';
    for (const r of roots) {
      try {
        const hit = r.querySelector(selector);
        if (hit) return hit;
      } catch (_) {}
    }
    return null;
  }

  function getAccessibleLabel(el) {
    if (!el) return "";
    const ownerDoc = el.ownerDocument || document;
    let raw = el.getAttribute("aria-label") || "";
    if (!raw) {
      const labelledBy = el.getAttribute("aria-labelledby");
      if (labelledBy) {
        raw = labelledBy
          .split(/\s+/)
          .map((id) => {
            const node = ownerDoc.getElementById(id);
            return node ? node.innerText || node.textContent || "" : "";
          })
          .filter(Boolean)
          .join(" ");
      }
    }
    if (
      !raw &&
      el.id &&
      (el.tagName === "INPUT" ||
        el.tagName === "TEXTAREA" ||
        el.tagName === "SELECT")
    ) {
      try {
        const lbl = ownerDoc.querySelector(
          'label[for="' + CSS.escape(el.id) + '"]'
        );
        if (lbl) raw = lbl.innerText || lbl.textContent || "";
      } catch (_) {}
    }
    if (
      !raw &&
      (el.tagName === "INPUT" ||
        el.tagName === "TEXTAREA" ||
        el.tagName === "SELECT")
    ) {
      const parentLabel = el.closest ? el.closest("label") : null;
      if (parentLabel) raw = parentLabel.innerText || parentLabel.textContent || "";
    }
    if (
      !raw &&
      el.tagName !== "INPUT" &&
      el.tagName !== "TEXTAREA" &&
      el.tagName !== "SELECT"
    ) {
      raw = el.innerText || el.textContent || "";
    }
    if (!raw) {
      raw =
        el.getAttribute("placeholder") ||
        el.getAttribute("title") ||
        el.getAttribute("alt") ||
        el.name ||
        el.id ||
        "";
    }
    return String(raw).replace(/\s+/g, " ").trim().slice(0, 120);
  }

  function normalizeLabel(raw) {
    return String(raw || "")
      .toLowerCase()
      .replace(/[^\p{L}\p{M}\p{N}\s]/gu, " ")
      .replace(/\s+/g, " ")
      .trim();
  }

  function labelsMatch(expected, actual) {
    const e = normalizeLabel(expected);
    if (!e) return true;
    const a = normalizeLabel(actual);
    if (!a) return false;
    return a === e || a.includes(e) || e.includes(a);
  }

  function isSensitive(el) {
    if (!el) return false;
    const t = (el.getAttribute("type") || "").toLowerCase();
    if (t === "password") return true;
    const ac = (el.getAttribute("autocomplete") || "").toLowerCase();
    if (
      ac.includes("password") ||
      ac.includes("cc-") ||
      ac.includes("one-time-code")
    ) {
      return true;
    }
    const meta = [
      el.name,
      el.id,
      el.getAttribute("placeholder"),
      el.getAttribute("aria-label"),
      getAccessibleLabel(el),
    ]
      .filter(Boolean)
      .join(" ");
    return SENSITIVE_RE.test(meta);
  }

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    try {
      if (typeof el.checkVisibility === "function") {
        if (
          !el.checkVisibility({
            checkOpacity: true,
            checkVisibilityCSS: true,
          })
        ) {
          return false;
        }
      }
    } catch (_) {}
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return false;
    try {
      const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
      const cs = win.getComputedStyle(el);
      if (
        !cs ||
        cs.display === "none" ||
        cs.visibility === "hidden" ||
        parseFloat(cs.opacity || "1") <= 0.05
      ) {
        return false;
      }
    } catch (_) {}
    return true;
  }

  function isDisabled(el) {
    if (!el) return true;
    if (el.disabled === true) return true;
    return (el.getAttribute("aria-disabled") || "").toLowerCase() === "true";
  }

  function isInViewport(el) {
    const rect = el.getBoundingClientRect();
    const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
    const vw = win.innerWidth || document.documentElement.clientWidth || 0;
    const vh = win.innerHeight || document.documentElement.clientHeight || 0;
    return (
      rect.bottom > 0 &&
      rect.right > 0 &&
      rect.top < vh &&
      rect.left < vw &&
      rect.width > 0 &&
      rect.height > 0
    );
  }

  function checkOcclusion(el) {
    const rect = el.getBoundingClientRect();
    const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
    const vw = win.innerWidth || document.documentElement.clientWidth || 0;
    const vh = win.innerHeight || document.documentElement.clientHeight || 0;
    const cx = Math.min(Math.max(rect.left + rect.width / 2, 1), Math.max(vw - 1, 1));
    const cy = Math.min(Math.max(rect.top + rect.height / 2, 1), Math.max(vh - 1, 1));
    const rootNode = el.getRootNode ? el.getRootNode() : el.ownerDocument;
    const hitHost =
      rootNode && typeof rootNode.elementFromPoint === "function"
        ? rootNode
        : el.ownerDocument || document;
    let topEl = null;
    try {
      topEl = hitHost.elementFromPoint(cx, cy);
    } catch (_) {}
    if (!topEl || topEl === el || el.contains(topEl) || topEl.contains(el)) {
      return { ok: true, cx, cy, blocker: "" };
    }
    const tag = (topEl.tagName || "overlay").toLowerCase();
    const txt = String(
      topEl.getAttribute("aria-label") ||
        topEl.innerText ||
        topEl.id ||
        topEl.className ||
        ""
    )
      .replace(/\s+/g, " ")
      .trim()
      .slice(0, 60);
    return {
      ok: false,
      cx,
      cy,
      blocker: tag + (txt ? ' "' + txt + '"' : ""),
    };
  }

  function checkFreshness(el, expectedSnapId) {
    if (!el) return "NOT_FOUND";
    if (expectedSnapId > 0) {
      const winSnap = Number(window.__pipPipSnapshotId || 0);
      const elSnap = Number(el.getAttribute("data-pip-snap-id") || 0);
      if (winSnap !== expectedSnapId || elSnap !== expectedSnapId) {
        return "STALE_SNAPSHOT";
      }
    }
    return "OK";
  }

  function setNativeValue(el, value) {
    const tag = (el.tagName || "").toUpperCase();
    try {
      el.dispatchEvent(
        new InputEvent("beforeinput", {
          bubbles: true,
          cancelable: true,
          inputType: "insertText",
          data: value,
        })
      );
    } catch (_) {}
    if (tag === "INPUT") {
      const setter = Object.getOwnPropertyDescriptor(
        window.HTMLInputElement.prototype,
        "value"
      )?.set;
      if (setter) setter.call(el, value);
      else el.value = value;
    } else if (tag === "TEXTAREA") {
      const setter = Object.getOwnPropertyDescriptor(
        window.HTMLTextAreaElement.prototype,
        "value"
      )?.set;
      if (setter) setter.call(el, value);
      else el.value = value;
    } else if (el.isContentEditable) {
      let inserted = false;
      try {
        if (typeof el.focus === "function") el.focus({ preventScroll: true });
        if (typeof document.execCommand === "function") {
          document.execCommand("selectAll", false, null);
          inserted = document.execCommand("insertText", false, value);
        }
      } catch (_) {}
      if (!inserted || String(el.textContent || "").trim() === "") {
        el.textContent = value;
      }
    } else {
      el.value = value;
    }
    try {
      el.dispatchEvent(
        new InputEvent("input", {
          bubbles: true,
          cancelable: true,
          inputType: "insertText",
          data: value,
        })
      );
    } catch (_) {
      el.dispatchEvent(new Event("input", { bubbles: true, cancelable: true }));
    }
    el.dispatchEvent(new Event("change", { bubbles: true, cancelable: true }));
  }

  function hasBlockingCaptchaOnScreen() {
    // Only treat VISIBLE interactive challenge widgets or visible challenge text as CAPTCHA.
    // Ignores invisible reCAPTCHA v3/Turnstile <script> tags in <head> and tiny background badges.
    const widgetSelectors = [
      'iframe[src*="recaptcha"]',
      'iframe[src*="hcaptcha"]',
      'iframe[src*="turnstile"]',
      'iframe[src*="arkoselabs"]',
      'iframe[src*="funcaptcha"]',
      '.cf-turnstile',
      '.g-recaptcha',
      '.h-captcha',
      '#cf-challenge-running'
    ].join(", ");
    const widgets = document.querySelectorAll(widgetSelectors);
    for (let i = 0; i < widgets.length; i++) {
      const w = widgets[i];
      if (w.closest && w.closest(".grecaptcha-badge")) continue;
      if ((w.getAttribute("data-size") || "").toLowerCase() === "invisible") continue;
      if (!isVisible(w)) continue;
      const r = w.getBoundingClientRect();
      if (r.width >= 60 && r.height >= 36) {
        return true;
      }
    }
    const bodyText = document.body ? (document.body.innerText || "").slice(0, 2500) : "";
    const titleText = document.title || "";
    return CAPTCHA_VISIBLE_TEXT_RE.test(bodyText) || /^just a moment/i.test(titleText.trim());
  }

  function takeSnapshotLocal(snapshotId) {
    window.__pipPipSnapshotId = snapshotId;
    const captchaDetected = hasBlockingCaptchaOnScreen();

    const roots = [];
    collectRoots(document, roots, 0);
    const SEL =
      'a, button, input, textarea, select, [role="button"], [role="link"], [role="textbox"], [role="menuitem"], [role="tab"], [role="checkbox"], [role="radio"], [role="option"], [role="switch"], [role="combobox"], [contenteditable]:not([contenteditable="false"]), [onclick]';

    const inVp = [];
    const offVp = [];
    const seen = new Set();

    for (const r of roots) {
      let nodes;
      try {
        nodes = r.querySelectorAll(SEL);
      } catch (_) {
        continue;
      }
      for (const el of nodes) {
        if (seen.has(el)) continue;
        seen.add(el);
        if (!isVisible(el)) continue;
        const rect = el.getBoundingClientRect();
        if (rect.width < 4 || rect.height < 4) continue;
        if (isInViewport(el)) {
          inVp.push(el);
        } else {
          offVp.push(el);
        }
      }
    }

    const ordered = inVp.concat(offVp).slice(0, IS_TOP ? 85 : 35);
    const elements = [];
    for (let i = 0; i < ordered.length; i++) {
      const el = ordered[i];
      const id = i + 1;
      el.setAttribute("data-pip-agent-id", String(id));
      el.setAttribute("data-pip-snap-id", String(snapshotId));
      const tag = (el.tagName || "").toLowerCase();
      const role = (el.getAttribute("role") || "").toLowerCase();
      const type = (el.getAttribute("type") || "").toLowerCase();
      const sens = isSensitive(el);
      const label = sens ? "" : getAccessibleLabel(el);
      const item = {
        id,
        tag,
        type,
        label,
        sensitive: sens,
        requiresApproval: !sens && APPROVAL_RE.test(label),
        role,
        inViewport: isInViewport(el),
        disabled: isDisabled(el),
        required: !!el.required || el.getAttribute("aria-required") === "true",
        hasValue: !sens && Boolean(el.value && String(el.value).length > 0),
      };
      if (typeof el.checked === "boolean") item.checked = el.checked;
      const ariaExp = el.getAttribute("aria-expanded");
      if (ariaExp === "true" || ariaExp === "false") {
        item.expanded = ariaExp === "true";
      }
      if (tag === "select" && !sens && el.options) {
        const opts = [];
        for (let k = 0; k < Math.min(el.options.length, 15); k++) {
          opts.push(String(el.options[k].text || el.options[k].value || "").trim());
        }
        item.options = opts;
      }
      elements.push(item);
    }

    const textExcerpt = document.body
      ? String(document.body.innerText || "").replace(/\s+/g, " ").trim().slice(0, IS_TOP ? 2500 : 700)
      : "";

    return {
      snapshot_id: snapshotId,
      url: location.href || "",
      title: document.title || "",
      captcha_detected: captchaDetected,
      elements,
      visible_text: textExcerpt,
    };
  }

  async function takeSnapshotAllFrames(snapshotId) {
    const topSnap = takeSnapshotLocal(snapshotId);
    frameRouteMap.clear();
    const mergedElements = [];
    for (const el of topSnap.elements) {
      mergedElements.push(el);
      frameRouteMap.set(el.id, { frameId: 0, localId: el.id });
    }
    let captchaDetected = Boolean(topSnap.captcha_detected);
    let nextId = mergedElements.length + 1;
    const subTexts = [];

    if (IS_TOP && bgPort) {
      const subframes = await querySubframes({ cmd: "snapshot", snapshotId });
      for (const sf of subframes) {
        const payload = sf && sf.payload;
        if (!payload) continue;
        if (payload.captcha_detected) captchaDetected = true;
        if (Array.isArray(payload.elements)) {
          for (const subEl of payload.elements) {
            if (mergedElements.length >= 95) break;
            const globalId = nextId++;
            frameRouteMap.set(globalId, {
              frameId: sf.frameId,
              localId: Number(subEl.id),
            });
            const copy = Object.assign({}, subEl, { id: globalId });
            mergedElements.push(copy);
          }
        }
        if (payload.visible_text && subTexts.length < 2) {
          subTexts.push(String(payload.visible_text).slice(0, 350));
        }
      }
    }

    let combinedText = topSnap.visible_text || "";
    if (subTexts.length > 0 && combinedText.length < 2200) {
      combinedText = (combinedText + " " + subTexts.join(" ")).trim().slice(0, 2500);
    }

    return {
      snapshot_id: snapshotId,
      url: topSnap.url,
      title: topSnap.title,
      captcha_detected: captchaDetected,
      elements: mergedElements,
      visible_text: combinedText,
    };
  }

  function captureFingerprint() {
    const bodyText = document.body ? String(document.body.innerText || "") : "";
    const elementCount = document.querySelectorAll("a, button, input, textarea, select").length;
    return {
      url: location.href || "",
      readyState: document.readyState || "complete",
      elementCount,
      textLength: bodyText.length,
      scrollY: Math.round(window.scrollY || 0),
      scrollHeight: Math.round(document.documentElement ? document.documentElement.scrollHeight : 0),
    };
  }

  // Event-driven MutationObserver wait (avoids heavy polling of body.innerText)
  function waitForDomStableObserver(maxWaitMs, quietMs) {
    const capMs = Math.min(Math.max(Number(maxWaitMs || 3500), 300), 6000);
    const settleMs = Math.min(Math.max(Number(quietMs || 420), 150), 1500);
    return new Promise((resolve) => {
      let done = false;
      let quietTimer = null;
      let maxTimer = null;
      let observer = null;

      const finish = () => {
        if (done) return;
        done = true;
        if (quietTimer) clearTimeout(quietTimer);
        if (maxTimer) clearTimeout(maxTimer);
        if (observer) {
          try {
            observer.disconnect();
          } catch (_) {}
        }
        const finalize = () => resolve(captureFingerprint());
        if (typeof requestAnimationFrame === "function") {
          requestAnimationFrame(() => finalize());
        } else {
          finalize();
        }
      };

      const bumpQuiet = () => {
        if (quietTimer) clearTimeout(quietTimer);
        quietTimer = setTimeout(() => {
          if (document.readyState === "complete" || document.readyState === "interactive") {
            finish();
          } else {
            bumpQuiet();
          }
        }, settleMs);
      };

      try {
        observer = new MutationObserver(() => bumpQuiet());
        const target = document.documentElement || document.body;
        if (target) {
          observer.observe(target, {
            childList: true,
            subtree: true,
            attributes: true,
            characterData: true,
          });
        }
      } catch (_) {}

      maxTimer = setTimeout(finish, capMs);
      bumpQuiet();
    });
  }

  // Lightweight Readability-style extractor: strips chrome/ads/nav and emits compact Markdown-like text
  function extractReadablePage() {
    const NOISE_SEL =
      "script, style, noscript, svg, canvas, iframe, nav, footer, aside, [role='navigation'], [role='banner'], [role='contentinfo'], [aria-hidden='true']";
    const candidates = Array.from(
      document.querySelectorAll("article, main, [role='main'], .post-content, .article-body, .entry-content")
    );
    let bestRoot = null;
    let bestScore = -1;
    for (const c of candidates) {
      if (!isVisible(c)) continue;
      const textLen = (c.innerText || "").trim().length;
      if (textLen < 80) continue;
      const linkLen = Array.from(c.querySelectorAll("a"))
        .reduce((acc, a) => acc + (a.innerText || "").length, 0);
      const density = textLen - linkLen * 0.6;
      if (density > bestScore) {
        bestScore = density;
        bestRoot = c;
      }
    }
    const sourceRoot = bestRoot || document.body || document.documentElement;
    if (!sourceRoot) return { title: document.title || "", url: location.href || "", text: "", chars: 0 };

    const clone = sourceRoot.cloneNode(true);
    try {
      clone.querySelectorAll(NOISE_SEL).forEach((n) => n.remove());
      clone.querySelectorAll("input, textarea, select").forEach((n) => n.remove());
    } catch (_) {}

    const lines = [];
    const seenLine = new Set();
    const blocks = clone.querySelectorAll("h1, h2, h3, h4, p, li, blockquote, pre, tr");
    if (blocks.length > 0) {
      for (const b of blocks) {
        const txt = String(b.innerText || b.textContent || "").replace(/\s+/g, " ").trim();
        if (txt.length < 3 || seenLine.has(txt)) continue;
        seenLine.add(txt);
        const tag = (b.tagName || "").toUpperCase();
        if (tag === "H1") lines.push("# " + txt);
        else if (tag === "H2") lines.push("## " + txt);
        else if (tag === "H3" || tag === "H4") lines.push("### " + txt);
        else if (tag === "LI") lines.push("- " + txt);
        else if (tag === "BLOCKQUOTE") lines.push("> " + txt);
        else lines.push(txt);
        if (lines.join("\n").length > 6000) break;
      }
    }
    const cleanText = (lines.length > 0 ? lines.join("\n") : String(clone.innerText || clone.textContent || ""))
      .replace(/\n{3,}/g, "\n\n")
      .trim()
      .slice(0, 6000);
    return {
      title: document.title || "",
      url: location.href || "",
      text: cleanText,
      chars: cleanText.length,
    };
  }

  // Optional Set-of-Marks visual overlay badges for Hybrid Vision Fallback (briefly drawn during screenshot)
  function setOverlayMarks(visible) {
    const LAYER_ID = "__pippip_som_layer__";
    const existing = document.getElementById(LAYER_ID);
    if (existing) existing.remove();
    if (!visible) return { ok: true, count: 0 };

    const layer = document.createElement("div");
    layer.id = LAYER_ID;
    layer.style.cssText =
      "position:fixed;inset:0;pointer-events:none;z-index:2147483647;overflow:hidden;";
    const tagged = document.querySelectorAll("[data-pip-agent-id]");
    let count = 0;
    for (const el of tagged) {
      if (!isVisible(el) || !isInViewport(el)) continue;
      if (isSensitive(el)) continue;
      const id = el.getAttribute("data-pip-agent-id");
      const rect = el.getBoundingClientRect();
      if (rect.width < 6 || rect.height < 6) continue;
      const box = document.createElement("div");
      box.style.cssText =
        "position:fixed;left:" +
        Math.max(0, rect.left) +
        "px;top:" +
        Math.max(0, rect.top) +
        "px;width:" +
        Math.max(8, rect.width) +
        "px;height:" +
        Math.max(8, rect.height) +
        "px;border:1.5px solid #ff5722;box-sizing:border-box;border-radius:3px;";
      const badge = document.createElement("span");
      badge.textContent = id;
      badge.style.cssText =
        "position:absolute;top:-1px;left:-1px;background:#ff5722;color:#fff;font:bold 10px/12px monospace;padding:0 3px;border-radius:2px;";
      box.appendChild(badge);
      layer.appendChild(box);
      count++;
      if (count >= 45) break;
    }
    (document.documentElement || document.body).appendChild(layer);
    return { ok: true, count };
  }

  function pressKeyOnActive(rawKey, allowApprovedSubmit) {
    const ALLOWED = {
      enter: "Enter",
      escape: "Escape",
      tab: "Tab",
      backspace: "Backspace",
      arrowdown: "ArrowDown",
      arrowup: "ArrowUp",
    };
    const norm = String(rawKey || "").trim().toLowerCase();
    const key = ALLOWED[norm];
    if (!key) return { status: "UNSUPPORTED_KEY" };

    const target = document.activeElement || document.body || document.documentElement;
    if (!target) return { status: "NOT_FOUND" };
    if (isSensitive(target) && norm === "enter") {
      return { status: "BLOCKED_SENSITIVE", reason: "Refused submitting sensitive field via Enter" };
    }
    const opts = { key, code: key, bubbles: true, cancelable: true };
    target.dispatchEvent(new KeyboardEvent("keydown", opts));
    if (norm === "enter") {
      target.dispatchEvent(new KeyboardEvent("keypress", opts));
    }
    target.dispatchEvent(new KeyboardEvent("keyup", opts));
    if (norm === "escape") {
      try {
        if (typeof target.blur === "function") target.blur();
      } catch (_) {}
    } else if (norm === "enter") {
      const form = target.closest ? target.closest("form") : null;
      if (form && (target.tagName === "INPUT" || target.tagName === "TEXTAREA")) {
        const submitLabel = (
          form.querySelector('button[type="submit"], input[type="submit"]')?.innerText ||
          form.querySelector('input[type="submit"]')?.value ||
          ""
        ).trim();
        if (!allowApprovedSubmit && APPROVAL_RE.test(submitLabel)) {
          return { status: "APPROVAL_REQUIRED", label: submitLabel };
        }
        try {
          if (typeof form.requestSubmit === "function") form.requestSubmit();
          else form.submit();
        } catch (_) {}
      }
    }
    return { status: "OK", key };
  }

  function applyDarkMode(enabled) {
    const id = "__pippip_dark_mode_style__";
    const existing = document.getElementById(id);
    if (!enabled) {
      if (existing) existing.remove();
      return { ok: true };
    }
    if (existing) return { ok: true };
    const style = document.createElement("style");
    style.id = id;
    style.textContent =
      ":root { color-scheme: dark !important; } html, body { background-color: #14161a; }";
    (document.head || document.documentElement).appendChild(style);
    return { ok: true };
  }

  function handleLocalCommand(msg) {
    const cmd = msg.cmd;
    switch (cmd) {
      case "snapshot":
        return takeSnapshotLocal(Number(msg.snapshotId || Date.now()));
      case "fingerprint":
        return captureFingerprint();
      case "wait_stable":
        return waitForDomStableObserver(msg.maxWaitMs, msg.quietMs);
      case "read_page":
        return extractReadablePage();
      case "overlay_marks":
        return setOverlayMarks(Boolean(msg.visible));
      case "press_key":
        return pressKeyOnActive(msg.key, Boolean(msg.allowApprovedSubmit));
      case "scroll": {
        const dir = String(msg.direction || "down");
        if (dir === "top") window.scrollTo({ top: 0, behavior: "smooth" });
        else if (dir === "bottom")
          window.scrollTo({
            top: document.documentElement.scrollHeight,
            behavior: "smooth",
          });
        else if (dir === "up")
          window.scrollBy({
            top: -Math.round(window.innerHeight * 0.78),
            behavior: "smooth",
          });
        else
          window.scrollBy({
            top: Math.round(window.innerHeight * 0.78),
            behavior: "smooth",
          });
        return { ok: true };
      }
      case "input_length": {
        const el = findAgentElement(msg.targetId);
        if (!el || isSensitive(el)) return { length: -1 };
        const val = el.isContentEditable ? el.textContent || "" : el.value || "";
        return { length: String(val).length };
      }
      case "click": {
        const el = findAgentElement(msg.targetId);
        const fresh = checkFreshness(el, Number(msg.snapshotId || 0));
        if (fresh !== "OK") return { status: fresh };
        if (isSensitive(el)) {
          return {
            status: "BLOCKED_SENSITIVE",
            reason: "Refused clicking sensitive field",
          };
        }
        if (isDisabled(el)) return { status: "DISABLED" };
        const actualLabel = getAccessibleLabel(el);
        if (!labelsMatch(msg.expectedLabel, actualLabel)) {
          return {
            status: "LABEL_MISMATCH",
            expected: String(msg.expectedLabel || ""),
            actual: actualLabel,
          };
        }
        try {
          el.scrollIntoView({ behavior: "instant", block: "center" });
        } catch (_) {}
        const occ = checkOcclusion(el);
        if (!occ.ok) return { status: "OCCLUDED", blocker: occ.blocker };
        const evtOpts = {
          bubbles: true,
          cancelable: true,
          view: window,
          clientX: occ.cx,
          clientY: occ.cy,
        };
        try {
          el.dispatchEvent(new PointerEvent("pointerdown", evtOpts));
        } catch (_) {}
        el.dispatchEvent(new MouseEvent("mousedown", evtOpts));
        if (typeof el.focus === "function") {
          try {
            el.focus({ preventScroll: true });
          } catch (_) {}
        }
        try {
          el.dispatchEvent(new PointerEvent("pointerup", evtOpts));
        } catch (_) {}
        el.dispatchEvent(new MouseEvent("mouseup", evtOpts));
        el.click();
        return { status: "OK" };
      }
      case "type": {
        const el = findAgentElement(msg.targetId);
        const fresh = checkFreshness(el, Number(msg.snapshotId || 0));
        if (fresh !== "OK") return { status: fresh };
        if (isSensitive(el)) {
          return {
            status: "BLOCKED_SENSITIVE",
            reason: "Blocked typing into sensitive field",
          };
        }
        if (isDisabled(el)) return { status: "DISABLED" };
        const actualLabel = getAccessibleLabel(el);
        if (!labelsMatch(msg.expectedLabel, actualLabel)) {
          return {
            status: "LABEL_MISMATCH",
            expected: String(msg.expectedLabel || ""),
            actual: actualLabel,
          };
        }
        try {
          el.scrollIntoView({ behavior: "instant", block: "center" });
        } catch (_) {}
        const occ = checkOcclusion(el);
        if (!occ.ok) return { status: "OCCLUDED", blocker: occ.blocker };
        if (typeof el.focus === "function") {
          try {
            el.focus({ preventScroll: true });
          } catch (_) {}
        }
        setNativeValue(el, String(msg.text || ""));
        return { status: "OK" };
      }
      case "select": {
        const el = findAgentElement(msg.targetId);
        const fresh = checkFreshness(el, Number(msg.snapshotId || 0));
        if (fresh !== "OK") return { status: fresh };
        if (isSensitive(el)) {
          return {
            status: "BLOCKED_SENSITIVE",
            reason: "Blocked modifying sensitive field",
          };
        }
        if (isDisabled(el)) return { status: "DISABLED" };
        const actualLabel = getAccessibleLabel(el);
        if (!labelsMatch(msg.expectedLabel, actualLabel)) {
          return {
            status: "LABEL_MISMATCH",
            expected: String(msg.expectedLabel || ""),
            actual: actualLabel,
          };
        }
        if ((el.tagName || "").toUpperCase() !== "SELECT" || !el.options) {
          return { status: "OPTION_NOT_FOUND", requested: String(msg.value || "") };
        }
        const wanted = String(msg.value || "").trim().toLowerCase();
        let matchIdx = -1;
        for (let i = 0; i < el.options.length; i++) {
          const opt = el.options[i];
          const val = String(opt.value || "").trim().toLowerCase();
          const txt = String(opt.text || "").trim().toLowerCase();
          if (val === wanted || txt === wanted || txt.includes(wanted)) {
            matchIdx = i;
            break;
          }
        }
        if (matchIdx < 0) {
          return { status: "OPTION_NOT_FOUND", requested: String(msg.value || "") };
        }
        el.selectedIndex = matchIdx;
        el.dispatchEvent(new Event("input", { bubbles: true }));
        el.dispatchEvent(new Event("change", { bubbles: true }));
        return { status: "OK" };
      }
      case "dom_html": {
        const html = document.documentElement
          ? document.documentElement.outerHTML.slice(0, 6000)
          : "";
        return { html };
      }
      case "storage_info": {
        try {
          const ls = [];
          for (let i = 0; i < Math.min(localStorage.length, 40); i++) {
            const k = localStorage.key(i);
            ls.push(k + " = " + String(localStorage.getItem(k) || "").slice(0, 120));
          }
          const info =
            "Cookies:\n" +
            (document.cookie || "(none)") +
            "\n\nlocalStorage:\n" +
            (ls.length ? ls.join("\n") : "(empty)");
          return { info };
        } catch (e) {
          return { info: "Storage unavailable: " + String(e) };
        }
      }
      case "dismiss_overlays": {
        const containerRe = /(cookie|consent|gdpr|onetrust|cybot|didomi|qc-cmp|truste|cc-banner|cc-window|privacy-banner)/i;
        const safeBtnRe = /^(accept(\s+all|\s+cookies|\s+and\s+continue)?|agree|i\s+agree|got\s+it|ok|okay|allow\s+all|dismiss|continue|close|accept\s*&\s*close|no\s+thanks|skip|গ্রহণ\s*করুন|বুঝেছি|ঠিক\s*আছে)$/i;
        const roots = [];
        collectRoots(document, roots, 0);
        for (const r of roots) {
          let btns;
          try {
            btns = r.querySelectorAll('button, [role="button"], a');
          } catch (_) {
            continue;
          }
          for (let i = 0; i < btns.length; i++) {
            const el = btns[i];
            if (isDisabled(el) || isSensitive(el)) continue;
            const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            if (!rect || rect.width < 12 || rect.height < 12) continue;
            const label = getAccessibleLabel(el);
            if (!label || !safeBtnRe.test(label.trim())) continue;
            if (APPROVAL_RE.test(label) || SENSITIVE_RE.test(label)) continue;
            let inConsent = false;
            let node = el;
            let hops = 0;
            while (node && hops < 7) {
              const marker = String(node.id || "") + " " + String(node.className || "") + " " + String(node.getAttribute ? node.getAttribute("aria-label") || "" : "");
              if (containerRe.test(marker)) {
                inConsent = true;
                break;
              }
              node = node.parentElement;
              hops++;
            }
            if (!inConsent) continue;
            try {
              el.click();
              return { dismissed: true, label: label.slice(0, 60) };
            } catch (_) {}
          }
        }
        return { dismissed: false, label: "" };
      }
      case "click_xy": {
        const nx = Number(msg.x);
        const ny = Number(msg.y);
        if (!Number.isFinite(nx) || !Number.isFinite(ny) || nx < 0 || nx > 1 || ny < 0 || ny > 1) {
          return { status: "NOT_FOUND" };
        }
        const px = Math.round(nx * (window.innerWidth || 1));
        const py = Math.round(ny * (window.innerHeight || 1));
        let el = document.elementFromPoint(px, py);
        let depth = 0;
        while (el && el.shadowRoot && typeof el.shadowRoot.elementFromPoint === "function" && depth < 4) {
          const inner = el.shadowRoot.elementFromPoint(px, py);
          if (!inner || inner === el) break;
          el = inner;
          depth++;
        }
        if (!el) return { status: "NOT_FOUND" };
        if (isSensitive(el)) {
          return { status: "BLOCKED_SENSITIVE", reason: "Blocked visual click on sensitive field" };
        }
        const label = getAccessibleLabel(el);
        if (APPROVAL_RE.test(label)) {
          return { status: "APPROVAL_REQUIRED", label: label || "Action" };
        }
        try {
          const opts = { bubbles: true, cancelable: true, view: window, clientX: px, clientY: py };
          el.dispatchEvent(new MouseEvent("mousedown", opts));
          el.dispatchEvent(new MouseEvent("mouseup", opts));
          el.dispatchEvent(new MouseEvent("click", opts));
        } catch (_) {
          try { el.click(); } catch (__) { return { status: "NOT_FOUND" }; }
        }
        return { status: "OK", label: label.slice(0, 60), tag: String(el.tagName || "").toLowerCase() };
      }
      case "dark_mode":
        return applyDarkMode(Boolean(msg.enabled));
      case "eval_js": {
        try {
          const fn = new Function("return (" + String(msg.code || "") + ")");
          const res = fn();
          return { result: res === undefined ? "undefined" : String(res) };
        } catch (e) {
          return { result: "Blocked or error: " + String(e) };
        }
      }
      default:
        return { error: "Unknown command: " + String(cmd) };
    }
  }

  function querySubframes(command) {
    if (!IS_TOP || !bgPort) return Promise.resolve([]);
    const relayId = "r_" + (++relayCounter) + "_" + Date.now();
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        pendingRelays.delete(relayId);
        resolve([]);
      }, 650);
      pendingRelays.set(relayId, (resMsg) => {
        clearTimeout(timer);
        resolve(Array.isArray(resMsg && resMsg.frames) ? resMsg.frames : []);
      });
      try {
        bgPort.postMessage({ type: "query_subframes", relayId, command });
      } catch (_) {
        clearTimeout(timer);
        pendingRelays.delete(relayId);
        resolve([]);
      }
    });
  }

  function relayToFrame(targetFrameId, command) {
    if (!IS_TOP || !bgPort) return Promise.resolve({ status: "NOT_FOUND" });
    const relayId = "f_" + (++relayCounter) + "_" + Date.now();
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        pendingRelays.delete(relayId);
        resolve({ status: "NOT_FOUND" });
      }, 2800);
      pendingRelays.set(relayId, (resMsg) => {
        clearTimeout(timer);
        resolve((resMsg && resMsg.payload) || { status: "NOT_FOUND" });
      });
      try {
        bgPort.postMessage({
          type: "relay_to_frame",
          relayId,
          targetFrameId,
          command,
        });
      } catch (_) {
        clearTimeout(timer);
        pendingRelays.delete(relayId);
        resolve({ status: "NOT_FOUND" });
      }
    });
  }

  async function handleCommand(msg) {
    const cmd = msg.cmd;
    if (cmd === "snapshot") {
      return takeSnapshotAllFrames(Number(msg.snapshotId || Date.now()));
    }
    if (
      IS_TOP &&
      (cmd === "click" || cmd === "type" || cmd === "select" || cmd === "input_length")
    ) {
      const route = frameRouteMap.get(Number(msg.targetId));
      if (route && route.frameId > 0) {
        const forwarded = Object.assign({}, msg, { targetId: route.localId });
        return relayToFrame(route.frameId, forwarded);
      }
    }
    const localRes = await handleLocalCommand(msg);
    if (IS_TOP && cmd === "dismiss_overlays" && localRes && !localRes.dismissed) {
      const subRes = await querySubframes({ cmd: "dismiss_overlays" });
      for (const sf of subRes) {
        if (sf && sf.payload && sf.payload.dismissed) {
          return sf.payload;
        }
      }
    }
    return localRes;
  }

  function connectBackgroundRelay() {
    try {
      bgPort = browser.runtime.connect({ name: "pippip-frame" });
      bgPort.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "frame_request") {
          Promise.resolve()
            .then(() => handleLocalCommand(msg.command || {}))
            .then((payload) => {
              try {
                bgPort.postMessage({
                  type: "frame_response",
                  subReqId: msg.subReqId,
                  payload,
                });
              } catch (_) {}
            })
            .catch((e) => {
              try {
                bgPort.postMessage({
                  type: "frame_response",
                  subReqId: msg.subReqId,
                  payload: { error: String(e) },
                });
              } catch (_) {}
            });
        } else if (
          (msg.type === "subframes_result" || msg.type === "frame_relay_result") &&
          msg.relayId
        ) {
          const resolver = pendingRelays.get(msg.relayId);
          if (resolver) {
            pendingRelays.delete(msg.relayId);
            resolver(msg);
          }
        }
      });
      bgPort.onDisconnect.addListener(() => {
        bgPort = null;
        setTimeout(connectBackgroundRelay, 1000);
      });
    } catch (_) {
      bgPort = null;
    }
  }

  let port = null;
  function connectNativeTopOnly() {
    if (!IS_TOP) return;
    try {
      port = browser.runtime.connectNative(NATIVE_APP);
      port.onMessage.addListener((msg) => {
        if (!msg || !msg.reqId) return;
        Promise.resolve()
          .then(() => handleCommand(msg))
          .then((payload) => {
            try {
              port.postMessage({ reqId: msg.reqId, payload });
            } catch (_) {}
          })
          .catch((e) => {
            try {
              port.postMessage({ reqId: msg.reqId, payload: { error: String(e) } });
            } catch (_) {}
          });
      });
      port.onDisconnect.addListener(() => {
        port = null;
        setTimeout(connectNativeTopOnly, 800);
      });
    } catch (_) {
      setTimeout(connectNativeTopOnly, 1200);
    }
  }

  connectBackgroundRelay();
  connectNativeTopOnly();
})();
