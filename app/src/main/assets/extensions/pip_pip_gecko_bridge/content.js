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

  function getParentContext(el) {
    if (!el) return "";
    const ownerDoc = el.ownerDocument || document;
    let node = el.parentElement;
    let hops = 0;
    while (node && hops < 6 && node !== ownerDoc.body && node !== ownerDoc.documentElement) {
      const tag = (node.tagName || "").toUpperCase();
      const role = (node.getAttribute("role") || "").toLowerCase();

      if (tag === "FIELDSET") {
        const legend = node.querySelector(":scope > legend");
        const txt = legend ? (legend.innerText || legend.textContent || "").trim() : "";
        if (txt) return txt.replace(/\s+/g, " ").slice(0, 40);
      }
      if (role === "dialog" || role === "alertdialog" || role === "group" || role === "region") {
        const aria = node.getAttribute("aria-label") || "";
        if (aria.trim()) return aria.replace(/\s+/g, " ").trim().slice(0, 40);
        const lby = node.getAttribute("aria-labelledby");
        if (lby) {
          const ref = ownerDoc.getElementById(lby.split(/\s+/)[0]);
          const txt = ref ? (ref.innerText || ref.textContent || "").trim() : "";
          if (txt) return txt.replace(/\s+/g, " ").slice(0, 40);
        }
      }
      if (tag === "TR") {
        const cell = node.querySelector("th, td");
        const txt = cell ? (cell.innerText || cell.textContent || "").replace(/\s+/g, " ").trim() : "";
        if (txt && txt.length >= 2 && txt.length <= 45) return txt.slice(0, 40);
      }
      if (
        tag === "SECTION" ||
        tag === "ARTICLE" ||
        tag === "DETAILS" ||
        (node.className && typeof node.className === "string" && /(card|panel|section|group|modal|step)/i.test(node.className))
      ) {
        const heading = node.querySelector(":scope > h1, :scope > h2, :scope > h3, :scope > h4, :scope > legend, :scope > summary, :scope > .card-title, :scope > .card-header");
        const txt = heading ? (heading.innerText || heading.textContent || "").replace(/\s+/g, " ").trim() : "";
        if (txt && txt.length >= 2) return txt.slice(0, 40);
      }
      node = node.parentElement;
      hops++;
    }
    return "";
  }

  // Ring buffer for transient toasts / live-region alerts so auto-dismissing notifications are never lost
  const capturedToasts = [];
  function pushToast(raw) {
    const clean = String(raw || "").replace(/\s+/g, " ").trim().slice(0, 120);
    if (!clean || clean.length < 3) return;
    if (capturedToasts.length > 0 && capturedToasts[capturedToasts.length - 1].text === clean) return;
    capturedToasts.push({ text: clean, ts: Date.now() });
    while (capturedToasts.length > 8) capturedToasts.shift();
  }

  let toastObserver = null;
  function setToastObserverActive(active) {
    if (!active) {
      if (toastObserver) {
        try { toastObserver.disconnect(); } catch (_) {}
        toastObserver = null;
      }
      return;
    }
    if (toastObserver) return;
    const TOAST_SEL =
      '[role="alert"], [role="status"], [aria-live="assertive"], [aria-live="polite"], .Toastify__toast, .toast, .snackbar, .swal2-html-container, .swal2-title, .ant-message-notice-content, .MuiSnackbarContent-message';
    try {
      toastObserver = new MutationObserver((mutations) => {
        for (const m of mutations) {
          for (const node of m.addedNodes || []) {
            if (!node || node.nodeType !== 1) continue;
            try {
              if (node.matches && node.matches(TOAST_SEL) && isVisible(node)) {
                pushToast(node.innerText || node.textContent || "");
              }
              if (node.querySelectorAll) {
                const nested = node.querySelectorAll(TOAST_SEL);
                for (let i = 0; i < Math.min(nested.length, 4); i++) {
                  if (isVisible(nested[i])) pushToast(nested[i].innerText || nested[i].textContent || "");
                }
              }
            } catch (_) {}
          }
          if (m.type === "characterData" && m.target && m.target.parentElement) {
            const host = m.target.parentElement.closest ? m.target.parentElement.closest(TOAST_SEL) : null;
            if (host && isVisible(host)) {
              pushToast(host.innerText || host.textContent || "");
            }
          }
        }
      });
      const target = document.documentElement || document.body;
      if (target) toastObserver.observe(target, { childList: true, subtree: true, characterData: true });
    } catch (_) {
      toastObserver = null;
    }
  }

  function captureFormErrorsAndToasts(consumeRecentToasts) {
    const errors = [];
    const seenErr = new Set();
    const addErr = (txt) => {
      const clean = String(txt || "").replace(/\s+/g, " ").trim().slice(0, 120);
      if (!clean || clean.length < 2 || seenErr.has(clean)) return;
      seenErr.add(clean);
      errors.push(clean);
    };

    const ERROR_SEL =
      '.invalid-feedback, .error-message, .field-error, .form-error, .help-block.error, .ant-form-item-explain-error, .MuiFormHelperText-root.Mui-error, .alert-danger, [role="alert"], [aria-invalid="true"]';
    try {
      const nodes = document.querySelectorAll(ERROR_SEL);
      for (let i = 0; i < Math.min(nodes.length, 30); i++) {
        const node = nodes[i];
        if (!isVisible(node)) continue;
        if (node.getAttribute("aria-invalid") === "true") {
          const lbl = isSensitive(node) ? "Sensitive field" : (getAccessibleLabel(node) || node.name || "Field");
          let msg = node.validationMessage || "";
          const errId = node.getAttribute("aria-errormessage") || node.getAttribute("aria-describedby") || "";
          if (!msg && errId) {
            const desc = document.getElementById(errId.split(/\s+/)[0]);
            if (desc) msg = desc.innerText || desc.textContent || "";
          }
          addErr(msg ? `${lbl}: ${msg}` : `${lbl} is invalid`);
        } else {
          addErr(node.innerText || node.textContent || "");
        }
        if (errors.length >= 6) break;
      }

      if (errors.length < 6) {
        const invalids = document.querySelectorAll("input:invalid, select:invalid, textarea:invalid");
        for (let i = 0; i < Math.min(invalids.length, 10); i++) {
          const inp = invalids[i];
          if (!isVisible(inp) || !inp.validationMessage) continue;
          const lbl = isSensitive(inp) ? "Sensitive field" : (getAccessibleLabel(inp) || "Field");
          addErr(`${lbl}: ${inp.validationMessage}`);
          if (errors.length >= 6) break;
        }
      }
    } catch (_) {}

    const now = Date.now();
    const recentToasts = [];
    const seenToast = new Set();
    for (let i = capturedToasts.length - 1; i >= 0; i--) {
      const t = capturedToasts[i];
      if (now - t.ts > 12000) continue;
      if (!seenToast.has(t.text) && !seenErr.has(t.text)) {
        seenToast.add(t.text);
        recentToasts.unshift(t.text);
        if (recentToasts.length >= 4) break;
      }
    }
    if (consumeRecentToasts) {
      capturedToasts.length = 0;
    }
    return { formErrors: errors, toasts: recentToasts };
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

  function normalizeDateValue(el, rawVal) {
    const type = ((el && el.getAttribute && el.getAttribute("type")) || "").toLowerCase();
    const s = String(rawVal || "").trim();
    if (!s) return s;
    if (type === "date" || type === "datetime-local" || type === "month") {
      let iso = null;
      let m = s.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(.*)$/);
      if (m) {
        const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3]);
        if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
          iso = `${String(y).padStart(4, "0")}-${String(mo).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
        }
      } else {
        m = s.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
        if (m) {
          const a = Number(m[1]), b = Number(m[2]), y = Number(m[3]);
          const day = b > 12 && a <= 12 ? b : a;
          const month = b > 12 && a <= 12 ? a : b;
          if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
            iso = `${String(y).padStart(4, "0")}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
          }
        } else {
          const months = { jan:1,january:1,feb:2,february:2,mar:3,march:3,apr:4,april:4,may:5,jun:6,june:6,jul:7,july:7,aug:8,august:8,sep:9,sept:9,september:9,oct:10,october:10,nov:11,november:11,dec:12,december:12 };
          m = s.match(/^(\d{1,2})\s+([a-zA-Z]+),?\s+(\d{4})$/);
          if (m && months[m[2].toLowerCase()]) {
            iso = `${String(m[3]).padStart(4, "0")}-${String(months[m[2].toLowerCase()]).padStart(2, "0")}-${String(Number(m[1])).padStart(2, "0")}`;
          }
        }
      }
      if (iso) {
        if (type === "month") return iso.slice(0, 7);
        if (type === "datetime-local" && !s.includes("T")) return iso + "T09:00";
        return iso;
      }
    }
    return s;
  }

  function setNativeValue(el, rawValue) {
    const value = normalizeDateValue(el, rawValue);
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
      const t = (el.getAttribute("type") || "").toLowerCase();
      if (t === "date" && !el.value && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
        try { el.valueAsDate = new Date(value + "T00:00:00Z"); } catch (_) {}
      }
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
    el.dispatchEvent(new Event("blur", { bubbles: true }));
  }

  function isCustomCombobox(el) {
    if (!el) return false;
    const role = (el.getAttribute("role") || "").toLowerCase();
    const hasPopup = (el.getAttribute("aria-haspopup") || "").toLowerCase();
    if (role === "combobox" || hasPopup === "listbox" || hasPopup === "menu") return true;
    const cls = typeof el.className === "string" ? el.className : "";
    return /(select2-selection|ant-select-selector|MuiSelect-select|custom-select|combobox)/i.test(cls);
  }

  function readComboboxOptions(el) {
    const opts = [];
    const seen = new Set();
    const ctrlId = el.getAttribute("aria-controls") || el.getAttribute("aria-owns") || "";
    const roots = [];
    if (ctrlId) {
      ctrlId.split(/\s+/).forEach((id) => {
        const node = document.getElementById(id);
        if (node) roots.push(node);
      });
    }
    for (const r of roots) {
      const items = r.querySelectorAll('[role="option"], li, [data-value]');
      for (let i = 0; i < Math.min(items.length, 15); i++) {
        const txt = String(items[i].innerText || items[i].textContent || "").replace(/\s+/g, " ").trim().slice(0, 60);
        if (txt && !seen.has(txt)) {
          seen.add(txt);
          opts.push(txt);
        }
      }
    }
    return opts;
  }

  async function selectCustomComboboxOption(el, wantedRaw) {
    const wanted = String(wantedRaw || "").trim().toLowerCase();
    if (!wanted) return { status: "OPTION_NOT_FOUND", requested: "" };

    try { el.scrollIntoView({ behavior: "instant", block: "center" }); } catch (_) {}
    if (typeof el.focus === "function") {
      try { el.focus({ preventScroll: true }); } catch (_) {}
    }
    try { el.click(); } catch (_) {}

    const tag = (el.tagName || "").toUpperCase();
    if (tag === "INPUT" || el.isContentEditable) {
      setNativeValue(el, wantedRaw);
    }
    await new Promise((r) => setTimeout(r, 170));

    const ctrlId = el.getAttribute("aria-controls") || el.getAttribute("aria-owns") || "";
    const optionContainers = [];
    if (ctrlId) {
      ctrlId.split(/\s+/).forEach((id) => {
        const node = document.getElementById(id);
        if (node && isVisible(node)) optionContainers.push(node);
      });
    }
    if (optionContainers.length === 0) {
      document.querySelectorAll('[role="listbox"], [role="menu"], .select2-results__options, .ant-select-dropdown, .MuiMenu-list, .dropdown-menu.show')
        .forEach((box) => { if (isVisible(box)) optionContainers.push(box); });
    }

    const candidates = [];
    const optSel = '[role="option"], [role="menuitem"], .select2-results__option, .ant-select-item-option, .MuiMenuItem-root, li';
    for (const box of optionContainers) {
      box.querySelectorAll(optSel).forEach((o) => { if (isVisible(o)) candidates.push(o); });
    }
    if (candidates.length === 0) {
      document.querySelectorAll('[role="option"]').forEach((o) => { if (isVisible(o)) candidates.push(o); });
    }

    let match = candidates.find((o) => String(o.innerText || o.textContent || "").replace(/\s+/g, " ").trim().toLowerCase() === wanted);
    if (!match) {
      match = candidates.find((o) => String(o.innerText || o.textContent || "").replace(/\s+/g, " ").trim().toLowerCase().includes(wanted));
    }
    if (!match) {
      return { status: "OPTION_NOT_FOUND", requested: String(wantedRaw || "") };
    }
    try { match.scrollIntoView({ behavior: "instant", block: "nearest" }); } catch (_) {}
    const rect = match.getBoundingClientRect();
    const opts = { bubbles: true, cancelable: true, view: window, clientX: rect.left + rect.width / 2, clientY: rect.top + rect.height / 2 };
    try { match.dispatchEvent(new MouseEvent("mousedown", opts)); } catch (_) {}
    try { match.dispatchEvent(new MouseEvent("mouseup", opts)); } catch (_) {}
    try { match.click(); } catch (_) {}
    return { status: "OK" };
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
      const pCtx = sens ? "" : getParentContext(el);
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
        parentContext: pCtx,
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
      } else if (!sens && isCustomCombobox(el)) {
        const comboOpts = readComboboxOptions(el);
        if (comboOpts.length > 0) item.options = comboOpts;
      }
      elements.push(item);
    }

    const textExcerpt = document.body
      ? String(document.body.innerText || "").replace(/\s+/g, " ").trim().slice(0, IS_TOP ? 2500 : 700)
      : "";
    const feedback = captureFormErrorsAndToasts(false);

    return {
      snapshot_id: snapshotId,
      url: location.href || "",
      title: document.title || "",
      captcha_detected: captchaDetected,
      elements,
      visible_text: textExcerpt,
      form_errors: feedback.formErrors,
      toasts: feedback.toasts,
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
    const mergedErrors = Array.isArray(topSnap.form_errors) ? topSnap.form_errors.slice() : [];
    const mergedToasts = Array.isArray(topSnap.toasts) ? topSnap.toasts.slice() : [];

    if (IS_TOP && bgPort) {
      const subframes = await querySubframes({ cmd: "snapshot", snapshotId });
      for (const sf of subframes) {
        const payload = sf && sf.payload;
        if (!payload) continue;
        if (payload.captcha_detected) captchaDetected = true;
        if (Array.isArray(payload.form_errors)) {
          for (const e of payload.form_errors) {
            if (mergedErrors.length < 6 && !mergedErrors.includes(e)) mergedErrors.push(e);
          }
        }
        if (Array.isArray(payload.toasts)) {
          for (const t of payload.toasts) {
            if (mergedToasts.length < 4 && !mergedToasts.includes(t)) mergedToasts.push(t);
          }
        }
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
      form_errors: mergedErrors,
      toasts: mergedToasts,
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
        const finalize = () => {
          const fp = captureFingerprint();
          const feedback = captureFormErrorsAndToasts(true);
          resolve(Object.assign({}, fp, { formErrors: feedback.formErrors, toasts: feedback.toasts }));
        };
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
      case "set_observer_active":
        setToastObserverActive(Boolean(msg.active));
        return { ok: true, active: Boolean(toastObserver) };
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
        flashTargetHighlight(el, "Click");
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
        flashTargetHighlight(el, "Type");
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
          if (isCustomCombobox(el)) {
            flashTargetHighlight(el, "Select");
            return selectCustomComboboxOption(el, msg.value);
          }
          return { status: "OPTION_NOT_FOUND", requested: String(msg.value || "") };
        }
        flashTargetHighlight(el, "Select");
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
        const matchedOpt = el.options[matchIdx];
        const selectSetter = window.HTMLSelectElement && Object.getOwnPropertyDescriptor(window.HTMLSelectElement.prototype, "value")?.set;
        if (selectSetter) selectSetter.call(el, matchedOpt.value);
        else el.selectedIndex = matchIdx;
        el.dispatchEvent(new Event("input", { bubbles: true }));
        el.dispatchEvent(new Event("change", { bubbles: true }));
        return { status: "OK" };
      }
      case "extract_tables": {
        return extractStructuredTables();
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

  function flashTargetHighlight(el, actionTag) {
    try {
      if (!el || !el.getBoundingClientRect || !document.body) return;
      const rect = el.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;
      const old = document.getElementById("__pip_pip_highlight_ring");
      if (old) old.remove();
      const ring = document.createElement("div");
      ring.id = "__pip_pip_highlight_ring";
      ring.style.cssText = [
        "position:fixed",
        "pointer-events:none",
        "z-index:2147483647",
        "left:" + Math.max(0, Math.round(rect.left - 3)) + "px",
        "top:" + Math.max(0, Math.round(rect.top - 3)) + "px",
        "width:" + Math.round(rect.width + 6) + "px",
        "height:" + Math.round(rect.height + 6) + "px",
        "border:2.5px solid #00E5A3",
        "border-radius:8px",
        "box-shadow:0 0 0 3px rgba(0,229,163,0.22), 0 0 14px rgba(0,229,163,0.45)",
        "transition:opacity 0.25s ease",
        "opacity:1",
      ].join(";");
      if (actionTag) {
        const pill = document.createElement("span");
        pill.textContent = "Pip " + actionTag;
        pill.style.cssText = [
          "position:absolute",
          "top:-18px",
          "left:0",
          "background:#00A37A",
          "color:#fff",
          "font:600 10px/1.2 sans-serif",
          "padding:2px 6px",
          "border-radius:6px",
          "white-space:nowrap",
        ].join(";");
        ring.appendChild(pill);
      }
      document.body.appendChild(ring);
      setTimeout(() => {
        ring.style.opacity = "0";
        setTimeout(() => {
          try { ring.remove(); } catch (_) {}
        }, 280);
      }, 650);
    } catch (_) {}
  }

  function extractStructuredTables() {
    try {
      const cleanCell = (s) => String(s || "").replace(/\s+/g, " ").trim().slice(0, 120);
      const isSensitiveContainer = (node) => {
        try {
          if (node.querySelector && node.querySelector('input[type="password"]')) return true;
        } catch (_) {}
        return false;
      };
      const tables = Array.from(document.querySelectorAll("table")).filter((t) => {
        if (!isVisible(t) || isSensitiveContainer(t)) return false;
        const rows = t.querySelectorAll("tr");
        return rows.length >= 2;
      });
      if (tables.length > 0) {
        tables.sort((a, b) => b.querySelectorAll("tr").length - a.querySelectorAll("tr").length);
        const best = tables[0];
        const allRows = Array.from(best.querySelectorAll("tr"));
        let headers = [];
        const dataRows = [];
        for (let i = 0; i < allRows.length && dataRows.length < 40; i++) {
          const r = allRows[i];
          const ths = Array.from(r.querySelectorAll("th"));
          const tds = Array.from(r.querySelectorAll("td"));
          if (i === 0 && ths.length >= 2 && tds.length === 0) {
            headers = ths.slice(0, 8).map((c) => cleanCell(c.innerText || c.textContent));
          } else if (tds.length >= 2) {
            const vals = tds.slice(0, 8).map((c) => cleanCell(c.innerText || c.textContent));
            if (vals.some((v) => v.length > 0)) dataRows.push(vals);
          } else if (ths.length >= 2 && headers.length === 0) {
            headers = ths.slice(0, 8).map((c) => cleanCell(c.innerText || c.textContent));
          }
        }
        if (dataRows.length > 0) {
          return {
            found: true,
            title: cleanCell(document.title || "Table"),
            url: location.href || "",
            headers,
            rows: dataRows,
          };
        }
      }

      // Fallback: extract repeated list/article cards with links
      const items = [];
      const listNodes = Array.from(document.querySelectorAll("article, main li, [role='listitem']"))
        .filter((el) => isVisible(el) && !isSensitiveContainer(el));
      const seenTitles = new Set();
      for (const node of listNodes) {
        if (items.length >= 25) break;
        const link = node.querySelector && node.querySelector("a[href]");
        const rawTitle = cleanCell((link && (link.innerText || link.textContent)) || node.innerText || "");
        if (rawTitle.length < 4 || seenTitles.has(rawTitle)) continue;
        seenTitles.add(rawTitle);
        const rawSnippet = cleanCell((node.innerText || "").replace(rawTitle, ""));
        const href = link && link.href ? String(link.href).slice(0, 200) : "";
        items.push([rawTitle, rawSnippet.slice(0, 100), href]);
      }
      if (items.length >= 3) {
        return {
          found: true,
          title: cleanCell(document.title || "Page List"),
          url: location.href || "",
          headers: ["Title", "Details", "Link"],
          rows: items,
        };
      }
      return { found: false, title: cleanCell(document.title || ""), url: location.href || "", headers: [], rows: [] };
    } catch (_) {
      return { found: false, title: "", url: location.href || "", headers: [], rows: [] };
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
        if (!msg) return;
        if (msg.cmd === "set_observer_active" && !msg.reqId) {
          setToastObserverActive(Boolean(msg.active));
          return;
        }
        if (!msg.reqId) return;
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
