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

export function formatCurrencyAmount(
  value: number,
  currency: string,
  mode: MoneyFractionMode = getMoneyFractionMode(),
) {
  const digits = getMoneyFractionDigits(mode);
  return new Intl.NumberFormat(undefined, {
    style: "currency",
    currency,
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(value);
}

export function formatCompactAmount(value: number) {
  const abs = Math.abs(Number(value || 0));
  const sign = Number(value || 0) < 0 ? "-" : "";
  if (abs >= 1_000_000_000) return `${sign}${(abs / 1_000_000_000).toFixed(abs >= 10_000_000_000 ? 0 : 1)}B`;
  if (abs >= 1_000_000) return `${sign}${(abs / 1_000_000).toFixed(abs >= 10_000_000 ? 0 : 1)}M`;
  if (abs >= 1_000) return `${sign}${(abs / 1_000).toFixed(abs >= 10_000 ? 0 : 1)}K`;
  return `${sign}${abs.toFixed(abs % 1 === 0 ? 0 : 1)}`;
}
