// Pip Pip Agent MV3 Content Script — strict safety enforcement
(() => {
  const SENSITIVE_RE = /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;
  const CAPTCHA_RE = /(recaptcha|hcaptcha|turnstile|cf-challenge|arkoselabs|funcaptcha|verify you are human|i'?m not a robot)/i;
  const APPROVAL_RE = /(pay\b|checkout|purchase|buy\s+now|place\s+order|confirm\s+order|subscribe|transfer|send\b|post\b|publish|reply|delete\b|remove\s+account|deactivate|cancel\s+subscription)/i;

  function isSensitive(el) {
    if (!el) return false;
    const type = (el.getAttribute("type") || "").toLowerCase();
    if (type === "password") return true;
    const ac = (el.getAttribute("autocomplete") || "").toLowerCase();
    if (ac.includes("password") || ac.includes("cc-") || ac.includes("one-time-code")) return true;
    const combined = [el.name, el.id, el.getAttribute("placeholder"), el.getAttribute("aria-label")].filter(Boolean).join(" ");
    return SENSITIVE_RE.test(combined);
  }

  function snapshotDom() {
    const htmlLower = (document.documentElement?.innerHTML || "").slice(0, 12000).toLowerCase();
    const captchaDetected = CAPTCHA_RE.test(htmlLower) || !!document.querySelector('iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"]');
    const items = [];
    let idx = 0;
    document.querySelectorAll("a, button, input, textarea, select, [role='button']").forEach((el) => {
      if (idx >= 80) return;
      const rect = el.getBoundingClientRect();
      if (rect.width === 0 || rect.height === 0) return;
      const sensitive = isSensitive(el);
      const label = ((el.innerText || el.getAttribute("aria-label") || el.getAttribute("placeholder") || el.name || "").trim()).slice(0, 120);
      idx += 1;
      el.setAttribute("data-pip-agent-id", String(idx));
      items.push({
        id: idx,
        tag: el.tagName.toLowerCase(),
        type: (el.getAttribute("type") || "").toLowerCase(),
        label: sensitive ? "[REDACTED_SENSITIVE_FIELD]" : label,
        sensitive,
        requiresApproval: !sensitive && APPROVAL_RE.test(label)
      });
    });
    return {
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
      const el = document.querySelector(`[data-pip-agent-id="${msg.targetId}"]`);
      if (!el) return sendResponse({ ok: false, error: "Element not found" });
      el.click();
      sendResponse({ ok: true });
    } else if (msg?.action === "type") {
      const el = document.querySelector(`[data-pip-agent-id="${msg.targetId}"]`);
      if (!el) return sendResponse({ ok: false, error: "Input not found" });
      if (isSensitive(el)) return sendResponse({ ok: false, blocked: true, error: "Blocked sensitive field" });
      el.focus();
      el.value = String(msg.text || "");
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
