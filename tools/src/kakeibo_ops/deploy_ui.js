let selectedJobId = null;
const SESSION_SETTINGS_KEY = "kakeiboDeployUiSettings";

const form = document.querySelector("#deploy-form");
const jobsEl = document.querySelector("#jobs");
const logEl = document.querySelector("#log");
const operationInput = document.querySelector("#operation");
const scopeAllInput = document.querySelector("#scopeAll");
const scopeOcrOnlyInput = document.querySelector("#scopeOcrOnly");
const scopeOptions = Array.from(document.querySelectorAll(".scope-option"));
const runButton = document.querySelector("#run-button");
const runWarning = document.querySelector("#run-warning");
const summaryTarget = document.querySelector("#summary-target");
const summaryDir = document.querySelector("#summary-dir");
const summaryOperation = document.querySelector("#summary-operation");
const summaryMode = document.querySelector("#summary-mode");
const logStatus = document.querySelector("#log-status");
const logStarted = document.querySelector("#log-started");
const logDuration = document.querySelector("#log-duration");
const attachedFiles = {
  sshKey: {
    input: document.querySelector("#sshKeyFile"),
    label: document.querySelector("#sshKeyFileName"),
    contentKey: "sshKeyFileContent",
    filenameKey: "sshKeyFileName",
    previewIcon: "KEY",
    syncName: false,
  },
};

const operationDefaults = {
  all: { remoteDir: "/opt/kakeibo", envFileName: "prod.env", secretsEnvName: ".env.prod" },
  "ocr-only": { remoteDir: "/opt/kakeibo-ocr", envFileName: "ocr.release.env", secretsEnvName: "ocr.env" },
};

function statusClass(status) {
  return `status ${status}`;
}

function readSessionSettings() {
  try {
    return JSON.parse(window.sessionStorage.getItem(SESSION_SETTINGS_KEY) || "{}");
  } catch {
    return {};
  }
}

function writeSessionSettings() {
  const settings = {
    operation: operationInput.value,
    scopeAll: scopeAllInput?.checked ?? true,
    scopeOcrOnly: scopeOcrOnlyInput?.checked ?? false,
    remoteDir: form.remoteDir.value,
    remoteUser: form.remoteUser.value,
    remoteHost: form.remoteHost.value,
    updateEnvFromConfig: form.updateEnvFromConfig?.checked ?? false,
    dryRun: form.dryRun.checked,
    sudo: form.sudo.checked,
  };
  try {
    window.sessionStorage.setItem(SESSION_SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Keep the deploy UI usable even when browser storage is disabled.
  }
}

function restoreSessionSettings() {
  const settings = readSessionSettings();
  for (const [key, value] of Object.entries(settings)) {
    if (key === "operation") continue;
    if (!form[key]) continue;
    if (form[key].type === "checkbox") {
      form[key].checked = Boolean(value);
    } else {
      form[key].value = value ?? "";
    }
  }
  return settings.operation;
}

function operationFromScope() {
  return "update-vm";
}

function scopeValue() {
  return scopeOcrOnlyInput?.checked ? "ocr-only" : "all";
}

function syncOperationFromScope() {
  operationInput.value = operationFromScope();
  for (const option of scopeOptions) {
    const input = option.querySelector("input");
    option.classList.toggle("selected", Boolean(input?.checked));
  }
}

function applyOperationDefaults({ force = false } = {}) {
  const defaults = operationDefaults[scopeValue()] || {};
  for (const [key, value] of Object.entries(defaults)) {
    if (form[key] && (force || !form[key].value)) form[key].value = value;
  }
}

function updateOperationFields() {
  syncOperationFromScope();
  const visible = new Set(["remoteDir", "envFiles", "sudo"]);
  for (const element of document.querySelectorAll("[data-field]")) {
    element.classList.toggle("visible", visible.has(element.dataset.field));
  }
  applyOperationDefaults();
  updateSummary();
}

function selectOperation(operation) {
  if (scopeOcrOnlyInput) scopeOcrOnlyInput.checked = operation === "ocr-only";
  if (scopeAllInput) scopeAllInput.checked = !scopeOcrOnlyInput?.checked;
  syncOperationFromScope();
  updateOperationFields();
  writeSessionSettings();
}

function currentOperationLabel() {
  return scopeValue() === "ocr-only" ? "Update VM - OCR only" : "Update VM - ALL";
}

async function readAttachedFile(config) {
  const file = config.input?.files?.[0];
  if (!file) return {};
  return {
    [config.filenameKey]: file.name,
    [config.contentKey]: await file.text(),
  };
}

async function buildPayload() {
  const attachments = Object.assign(
    {},
    ...(await Promise.all(Object.values(attachedFiles).map((config) => readAttachedFile(config)))),
  );
  return {
    operation: operationInput.value,
    scope: scopeValue(),
    remoteDir: form.remoteDir.value,
    envFileName: operationDefaults[scopeValue()]?.envFileName || "",
    secretsEnvName: operationDefaults[scopeValue()]?.secretsEnvName || "",
    remoteUser: form.remoteUser.value,
    remoteHost: form.remoteHost.value,
    sshKey: "",
    updateEnvFromConfig: form.updateEnvFromConfig?.checked ?? false,
    dryRun: form.dryRun.checked,
    sudo: form.sudo.checked,
    ...attachments,
  };
}

function targetText() {
  const user = form.remoteUser.value.trim();
  const host = form.remoteHost.value.trim();
  if (user && host) return `${user}@${host}`;
  return host || "Not set";
}

function updateSummary() {
  const dryRun = form.dryRun.checked;
  if (summaryTarget) summaryTarget.textContent = targetText();
  if (summaryDir) summaryDir.textContent = form.remoteDir.value || "Not set";
  if (summaryOperation) summaryOperation.textContent = currentOperationLabel();
  if (summaryMode) summaryMode.textContent = dryRun ? "Dry run" : "Live deploy";
  if (runButton) runButton.textContent = dryRun ? "Preview commands" : "Run deploy to VM";
  if (runWarning) runWarning.hidden = dryRun;
}

async function startDeploy(event) {
  event.preventDefault();
  writeSessionSettings();
  if (!form.dryRun.checked && !window.confirm("Run deploy to the selected VM? This will restart services.")) {
    return;
  }
  const button = form.querySelector("button[type=submit]");
  button.disabled = true;
  try {
    const response = await fetch("/api/deploy", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(await buildPayload()),
    });
    const job = await response.json();
    if (!response.ok) throw new Error(job.error || "Deploy request failed.");
    selectedJobId = job.id;
    await refreshJobs();
    await refreshSelectedJob();
  } catch (error) {
    logEl.textContent = error.message;
  } finally {
    button.disabled = false;
  }
}

function updateAttachedFileLabel(config) {
  const file = config.input?.files?.[0];
  if (!config.label) return;
  if (!file) {
    config.label.classList.remove("attached");
    config.label.hidden = true;
    config.label.replaceChildren();
    return;
  }
  config.label.classList.add("attached");
  config.label.hidden = false;
  config.label.replaceChildren();
  const icon = document.createElement("span");
  icon.className = "file-state-icon";
  icon.textContent = config.previewIcon;
  const name = document.createElement("strong");
  name.className = "file-state-name";
  name.textContent = file.name;
  const clear = document.createElement("button");
  clear.className = "file-clear";
  clear.type = "button";
  clear.textContent = "Delete";
  clear.setAttribute("aria-label", `Delete ${file.name}`);
  clear.addEventListener("click", () => clearAttachedFile(config));
  config.label.append(icon, name, clear);
  writeSessionSettings();
}

function clearAttachedFile(config) {
  if (config.input) config.input.value = "";
  updateAttachedFileLabel(config);
}

async function refreshJobs() {
  const response = await fetch("/api/jobs");
  const data = await response.json();
  if (!data.jobs.length) {
    jobsEl.innerHTML = '<div class="empty">No deploy jobs yet.</div>';
    return;
  }
  if (!selectedJobId) selectedJobId = data.jobs[0].id;
  jobsEl.innerHTML = "";
  for (const job of data.jobs) {
    const item = document.createElement("button");
    item.type = "button";
    item.className = `job${job.id === selectedJobId ? " active" : ""}`;
    item.innerHTML = `
      <div class="job-top">
        <span class="job-id">${job.operationLabel || job.id}</span>
        <span class="${statusClass(job.status)}">${job.status}</span>
      </div>
      <div class="meta">${job.createdAt} | ${job.target || "-"} | rc ${job.returnCode ?? "-"}</div>
    `;
    item.addEventListener("click", async () => {
      selectedJobId = job.id;
      await refreshJobs();
      await refreshSelectedJob();
    });
    jobsEl.appendChild(item);
  }
}

async function refreshSelectedJob() {
  if (!selectedJobId) return;
  const response = await fetch(`/api/jobs/${selectedJobId}`);
  const job = await response.json();
  if (!response.ok) {
    logEl.textContent = job.error || "Job not found.";
    return;
  }
  const commands = job.commands || [job.command];
  const commandLog = commands.map((command) => "> " + command.join(" ")).join("\n");
  if (logStatus) logStatus.textContent = job.status || "Idle";
  if (logStarted) logStarted.textContent = job.startedAt || job.createdAt || "-";
  if (logDuration) logDuration.textContent = job.duration || "-";
  logEl.textContent = [commandLog, "", job.logs || "Waiting for output..."].join("\n");
  logEl.scrollTop = logEl.scrollHeight;
}

async function tick() {
  await refreshJobs();
  await refreshSelectedJob();
}

scopeAllInput?.addEventListener("change", () => {
  if (scopeAllInput.checked && scopeOcrOnlyInput) scopeOcrOnlyInput.checked = false;
  if (!scopeAllInput.checked && !scopeOcrOnlyInput?.checked) scopeAllInput.checked = true;
  syncOperationFromScope();
  applyOperationDefaults({ force: true });
  updateOperationFields();
  writeSessionSettings();
});
scopeOcrOnlyInput?.addEventListener("change", () => {
  if (scopeOcrOnlyInput.checked && scopeAllInput) scopeAllInput.checked = false;
  if (!scopeOcrOnlyInput.checked && !scopeAllInput?.checked) scopeAllInput.checked = true;
  syncOperationFromScope();
  applyOperationDefaults({ force: true });
  updateOperationFields();
  writeSessionSettings();
});

form.addEventListener("submit", startDeploy);
for (const element of form.querySelectorAll("input[type='text'], input[type='checkbox']")) {
  element.addEventListener("input", writeSessionSettings);
  element.addEventListener("input", updateSummary);
  element.addEventListener("change", writeSessionSettings);
  element.addEventListener("change", updateSummary);
}
for (const config of Object.values(attachedFiles)) {
  config.input?.addEventListener("change", () => updateAttachedFileLabel(config));
  updateAttachedFileLabel(config);
}
document.querySelector("#refresh")?.addEventListener("click", tick);
document.querySelector("#refresh-log")?.addEventListener("click", tick);
document.querySelector("#copy-log")?.addEventListener("click", async () => {
  await navigator.clipboard?.writeText(logEl.textContent || "");
});
selectOperation(restoreSessionSettings() || operationInput.value);
updateSummary();
tick();
window.setInterval(tick, 2500);
