import { bffRequest } from "../../lib/bff-request";
import type {
  BankImportRule,
  BankImportRuleTemplate,
  BankSourceMode,
  MufgCommitRequest,
  MufgCommitResponse,
  MufgPreviewResponse,
  MufgSetupResponse,
} from "./model";

export async function getMufgSetup(): Promise<MufgSetupResponse> {
  return bffRequest<MufgSetupResponse>("/banks/mufg/setup");
}

export async function previewMufgImport(
  file: File,
  accountId: string,
  sourceMode: BankSourceMode = "STRICT",
): Promise<MufgPreviewResponse> {
  const formData = new FormData();
  formData.append("file", file);
  formData.append("accountId", accountId);
  formData.append("sourceMode", sourceMode);

  return bffRequest<MufgPreviewResponse>("/banks/mufg/imports/preview", {
    method: "POST",
    body: formData,
  });
}

export async function commitMufgImport(request: MufgCommitRequest): Promise<MufgCommitResponse> {
  return bffRequest<MufgCommitResponse>("/banks/mufg/imports/commit", {
    method: "POST",
    json: request,
  });
}

export async function listMufgRules(): Promise<BankImportRule[]> {
  return bffRequest<BankImportRule[]>("/banks/mufg/rules");
}

export async function createMufgRule(rule: {
  name: string;
  sourceAccountId?: string | null;
  priority?: number;
  condition: unknown;
  actionKind: string;
  suggestedCategoryId?: string | null;
  suggestedTargetAccountId?: string | null;
  applicationMode?: string;
}): Promise<BankImportRule> {
  return bffRequest<BankImportRule>("/banks/mufg/rules", {
    method: "POST",
    json: rule,
  });
}

export async function updateMufgRule(
  ruleId: string,
  rule: {
    name?: string;
    enabled?: boolean;
    priority?: number;
    condition?: unknown;
    actionKind?: string;
    suggestedCategoryId?: string | null;
    suggestedTargetAccountId?: string | null;
    applicationMode?: string;
  },
): Promise<BankImportRule> {
  return bffRequest<BankImportRule>(`/banks/mufg/rules/${encodeURIComponent(ruleId)}`, {
    method: "PATCH",
    json: rule,
  });
}

export async function deleteMufgRule(ruleId: string): Promise<void> {
  await bffRequest<void>(`/banks/mufg/rules/${encodeURIComponent(ruleId)}/delete`, {
    method: "POST",
  });
}

export async function listMufgTemplates(): Promise<BankImportRuleTemplate[]> {
  return bffRequest<BankImportRuleTemplate[]>("/banks/mufg/rule-templates");
}

export async function enableMufgTemplate(templateKey: string): Promise<BankImportRule> {
  return bffRequest<BankImportRule>(`/banks/mufg/rule-templates/${encodeURIComponent(templateKey)}/enable`, {
    method: "POST",
  });
}
