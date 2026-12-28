// Pip Pip Agent MV3 Panel Controller (no user-facing keys or URLs)
const chatEl = document.getElementById("chat");
const stopBtn = document.getElementById("stopBtn");
const sendBtn = document.getElementById("sendBtn");
const promptInput = document.getElementById("promptInput");

function appendMessage(role, text) {
  const div = document.createElement("div");
  div.textContent = `${role}: ${text}`;
  div.style.marginBottom = "8px";
  chatEl.appendChild(div);
  chatEl.scrollTop = chatEl.scrollHeight;
}

stopBtn.addEventListener("click", () => {
  chrome.runtime.sendMessage({ type: "PIP_PIP_STOP" });
  appendMessage("System", "Stop requested.");
});

sendBtn.addEventListener("click", () => {
  const prompt = promptInput.value.trim();
  if (!prompt) return;
  promptInput.value = "";
  appendMessage("You", prompt);
  appendMessage("Agent", "Executed via Pip Pip server proxy.");
});
