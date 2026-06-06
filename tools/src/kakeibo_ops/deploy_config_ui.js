const statusEl = document.querySelector("#github-token-status");
const messageEl = document.querySelector("#config-message");
const form = document.querySelector("#github-token-form");
const tokenInput = document.querySelector("#githubToken");
const deleteButton = document.querySelector("#delete-github-token");
const envForm = document.querySelector("#env-settings-form");
const envFileInput = document.querySelector("#envSettingsFile");
const envFileNameEl = document.querySelector("#env-settings-file-name");
const envSettingsEl = document.querySelector("#env-settings");
const envSettingsFilter = document.querySelector("#env-settings-filter");
const envVersionSelect = document.querySelector("#env-version-select");
const envVersionRollback = document.querySelector("#env-version-rollback");
const settingModal = document.querySelector("#env-setting-modal");
const settingModalTitle = document.querySelector("#env-setting-modal-title");
const settingModalMode = document.querySelector("#env-setting-modal-mode");
const settingModalValue = document.querySelector("#env-setting-modal-value");
const settingModalActions = document.querySelector("#env-setting-modal-actions");
const settingModalSave = document.querySelector("#env-setting-modal-save");
const settingModalClose = document.querySelector("#env-setting-modal-close");
let envSettings = [];
let envVersions = [];
let activeModalKey = "";

function setMessage(message, kind = "info") {
  if (!messageEl) return;
  messageEl.textContent = message;
  messageEl.className = `config-message ${kind}`;
}

function renderTokenStatus(status) {
  if (!statusEl) return;
  statusEl.replaceChildren();
  const badge = document.createElement("span");
  const text = document.createElement("span");
  text.className = "config-status-text";
  if (!status?.configured) {
    badge.className = "status failed";
    badge.textContent = "not configured";
    text.textContent = "No GitHub access token is stored.";
    statusEl.append(badge, text);
    return;
  }
  badge.className = "status succeeded";
  badge.textContent = "configured";
  text.textContent = "Token ending in ";
  const suffix = document.createElement("strong");
  suffix.textContent = `...${status.last4 || "****"}`;
  text.append(suffix);
  const meta = document.createElement("span");
  meta.className = "meta";
  meta.textContent = `updated ${status.updatedAt || "-"}`;
  statusEl.append(badge, text, meta);
}

function displayValue(value) {
  const text = String(value ?? "");
  if (text.length <= 32) return text;
  return `${text.slice(0, 32)}...`;
}

function displayDate(value) {
  return String(value || "-").split("T")[0] || "-";
}

function currentFilter() {
  return (envSettingsFilter?.value || "").trim().toLowerCase();
}

function filteredEnvSettings() {
  const filter = currentFilter();
  if (!filter) return envSettings;
  return envSettings.filter((setting) => setting.key.toLowerCase().includes(filter));
}

function renderEnvSettings(settings = envSettings) {
  envSettings = [...settings].sort((left, right) => left.key.localeCompare(right.key));
  if (!envSettingsEl) return;
  envSettingsEl.replaceChildren();
  const visibleSettings = filteredEnvSettings();
  if (!visibleSettings.length) {
    const row = document.createElement("tr");
    const cell = document.createElement("td");
    cell.colSpan = 4;
    cell.className = "empty-cell";
    cell.textContent = envSettings.length ? "No params match the current filter." : "No VM .env settings are stored.";
    row.append(cell);
    envSettingsEl.append(row);
    return;
  }
  for (const setting of visibleSettings) {
    const row = document.createElement("tr");
    const key = document.createElement("td");
    const value = document.createElement("td");
    const updated = document.createElement("td");
    const action = document.createElement("td");
    action.className = "config-row-actions";
    key.textContent = setting.key;
    value.textContent = displayValue(setting.value);
    value.title = String(setting.value ?? "");
    updated.textContent = displayDate(setting.updatedAt);
    const editButton = document.createElement("button");
    editButton.className = "btn btn-outline-primary btn-sm";
    editButton.type = "button";
    editButton.textContent = "Edit";
    editButton.addEventListener("click", () => openEnvSettingModal(setting.key, "edit"));
    const deleteSettingButton = document.createElement("button");
    deleteSettingButton.className = "btn btn-outline-danger btn-sm";
    deleteSettingButton.type = "button";
    deleteSettingButton.textContent = "Delete";
    deleteSettingButton.addEventListener("click", () => deleteEnvSetting(setting.key));
    action.append(editButton, deleteSettingButton);
    row.append(key, value, updated, action);
    envSettingsEl.append(row);
  }
}

function renderEnvVersions(versions = envVersions) {
  envVersions = versions;
  if (!envVersionSelect) return;
  envVersionSelect.replaceChildren();
  if (!envVersions.length) {
    const option = document.createElement("option");
    option.value = "";
    option.textContent = "No versions yet";
    envVersionSelect.append(option);
    if (envVersionRollback) envVersionRollback.disabled = true;
    return;
  }
  for (const version of envVersions) {
    const option = document.createElement("option");
    option.value = String(version.id);
    option.textContent = version.name;
    envVersionSelect.append(option);
  }
  if (envVersionRollback) envVersionRollback.disabled = false;
}

async function loadConfig() {
  const response = await fetch("/api/config");
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || "Failed to load config.");
  renderTokenStatus(data.githubToken);
  renderEnvSettings(data.envSettings || []);
  renderEnvVersions(data.envVersions || []);
}

async function fetchEnvSettingValue(key) {
  const response = await fetch(`/api/config/env-settings/${encodeURIComponent(key)}`);
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || `Failed to load ${key}.`);
  return data.value || "";
}

async function saveToken(event) {
  event.preventDefault();
  const token = tokenInput?.value || "";
  const response = await fetch("/api/config/github-token", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ token }),
  });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to save token.", "error");
    return;
  }
  if (tokenInput) tokenInput.value = "";
  renderTokenStatus(data.githubToken);
  setMessage("GitHub access token saved.", "success");
}

async function deleteToken() {
  const response = await fetch("/api/config/github-token", { method: "DELETE" });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to delete token.", "error");
    return;
  }
  renderTokenStatus(data.githubToken);
  setMessage("GitHub access token deleted.", "success");
}

function renderEnvFileName() {
  if (!envFileNameEl) return;
  const file = envFileInput?.files?.[0];
  if (!file) {
    envFileNameEl.classList.remove("attached");
    envFileNameEl.hidden = true;
    envFileNameEl.replaceChildren();
    return;
  }
  envFileNameEl.classList.add("attached");
  envFileNameEl.hidden = false;
  envFileNameEl.replaceChildren();
  const icon = document.createElement("span");
  icon.className = "file-state-icon";
  icon.textContent = "ENV";
  const name = document.createElement("strong");
  name.className = "file-state-name";
  name.textContent = file.name;
  envFileNameEl.append(icon, name);
}

async function importEnvSettings(event) {
  event.preventDefault();
  const file = envFileInput?.files?.[0];
  if (!file) {
    setMessage("Choose a .env file to import.", "error");
    return;
  }
  const response = await fetch("/api/config/env-settings", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ filename: file.name, content: await file.text() }),
  });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to import .env settings.", "error");
    return;
  }
  if (envFileInput) envFileInput.value = "";
  renderEnvFileName();
  renderEnvSettings(data.envSettings || []);
  renderEnvVersions(data.envVersions || []);
  setMessage(`Imported ${data.imported || 0} .env settings.`, "success");
}

function closeEnvSettingModal() {
  if (!settingModal) return;
  settingModal.hidden = true;
  activeModalKey = "";
  if (settingModalValue) {
    settingModalValue.value = "";
    settingModalValue.readOnly = false;
  }
}

async function openEnvSettingModal(key) {
  try {
    const value = await fetchEnvSettingValue(key);
    activeModalKey = key;
    if (settingModalTitle) settingModalTitle.textContent = key;
    if (settingModalMode) settingModalMode.textContent = "Edit value";
    if (settingModalValue) {
      settingModalValue.value = value;
      settingModalValue.readOnly = false;
    }
    if (settingModalActions) settingModalActions.hidden = false;
    if (settingModal) settingModal.hidden = false;
    settingModalValue?.focus();
  } catch (error) {
    setMessage(error.message, "error");
  }
}

async function saveEnvSettingFromModal() {
  if (!activeModalKey) return;
  const response = await fetch(`/api/config/env-settings/${encodeURIComponent(activeModalKey)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ value: settingModalValue?.value || "" }),
  });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to update setting.", "error");
    return;
  }
  const updatedKey = activeModalKey;
  closeEnvSettingModal();
  renderEnvSettings(data.envSettings || []);
  renderEnvVersions(data.envVersions || []);
  setMessage(`${updatedKey} updated.`, "success");
}

async function deleteEnvSetting(key) {
  if (!window.confirm(`Delete ${key}?`)) return;
  const response = await fetch(`/api/config/env-settings/${encodeURIComponent(key)}`, { method: "DELETE" });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to delete setting.", "error");
    return;
  }
  renderEnvSettings(data.envSettings || []);
  renderEnvVersions(data.envVersions || []);
  setMessage(`${key} deleted.`, "success");
}

async function rollbackEnvSettings() {
  const versionId = envVersionSelect?.value || "";
  const versionName = envVersionSelect?.selectedOptions?.[0]?.textContent || versionId;
  if (!versionId) return;
  if (!window.confirm(`Rollback .env settings to ${versionName}?`)) return;
  const response = await fetch("/api/config/env-setting-versions/rollback", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ versionId }),
  });
  const data = await response.json();
  if (!response.ok) {
    setMessage(data.error || "Failed to rollback config.", "error");
    return;
  }
  renderEnvSettings(data.envSettings || []);
  renderEnvVersions(data.envVersions || []);
  setMessage(`Rolled back to ${versionName}.`, "success");
}

form?.addEventListener("submit", saveToken);
deleteButton?.addEventListener("click", deleteToken);
envForm?.addEventListener("submit", importEnvSettings);
envFileInput?.addEventListener("change", renderEnvFileName);
envSettingsFilter?.addEventListener("input", () => renderEnvSettings());
envVersionRollback?.addEventListener("click", rollbackEnvSettings);
settingModalSave?.addEventListener("click", saveEnvSettingFromModal);
settingModalClose?.addEventListener("click", closeEnvSettingModal);
settingModal?.querySelector("[data-modal-close]")?.addEventListener("click", closeEnvSettingModal);
window.addEventListener("keydown", (event) => {
  if (event.key === "Escape" && settingModal && !settingModal.hidden) closeEnvSettingModal();
});
renderEnvFileName();
loadConfig().catch((error) => setMessage(error.message, "error"));
