/** Copies text through the browser Clipboard API with a legacy document fallback. */
export async function copyTextToClipboard(text: string): Promise<void> {
  let clipboardFailure: unknown;

  if (typeof navigator !== "undefined" && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return;
    } catch (reason) {
      clipboardFailure = reason;
    }
  }

  if (typeof document === "undefined" || !document.body || typeof document.execCommand !== "function") {
    throw clipboardFailure instanceof Error ? clipboardFailure : new Error("Clipboard unavailable");
  }

  const textarea = document.createElement("textarea");
  textarea.value = text;
  textarea.setAttribute("readonly", "");
  textarea.style.position = "fixed";
  textarea.style.opacity = "0";
  document.body.appendChild(textarea);
  textarea.select();

  try {
    if (!document.execCommand("copy")) {
      throw clipboardFailure instanceof Error ? clipboardFailure : new Error("Clipboard unavailable");
    }
  } finally {
    textarea.remove();
  }
}
