export type MoneyFractionMode = "two_decimals" | "integer";

export const MONEY_FRACTION_MODE_KEY = "settings:moneyFractionMode";

function isBrowser() {
  return typeof window !== "undefined";
}

export function getMoneyFractionMode(): MoneyFractionMode {
  if (!isBrowser()) return "two_decimals";
  const raw = localStorage.getItem(MONEY_FRACTION_MODE_KEY);
  return raw === "integer" ? "integer" : "two_decimals";
}

export function setMoneyFractionMode(mode: MoneyFractionMode) {
  if (!isBrowser()) return;
  localStorage.setItem(MONEY_FRACTION_MODE_KEY, mode);
}

export function getMoneyFractionDigits(mode: MoneyFractionMode = getMoneyFractionMode()) {
  return mode === "integer" ? 0 : 2;
}

export function formatNumberAmount(value: number, mode: MoneyFractionMode = getMoneyFractionMode()) {
  const digits = getMoneyFractionDigits(mode);
  return Number(value || 0).toLocaleString(undefined, {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
}

export function formatCurrencyAmount(value: number, currency: string, mode: MoneyFractionMode = getMoneyFractionMode()) {
  const digits = getMoneyFractionDigits(mode);
  return new Intl.NumberFormat(undefined, {
    style: "currency",
    currency,
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(value);
}
