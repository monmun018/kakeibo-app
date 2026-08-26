import { formatCompactMoney } from "./money-format";

export function formatCalendarCompactAmount(value: number, locale: string, currency?: string): string {
  if (currency) {
    return formatCompactMoney(value, currency, { locale });
  }

  const absolute = Math.abs(Number(value) || 0);
  const divisor = absolute >= 1_000_000 ? 1_000_000 : absolute >= 1_000 ? 1_000 : 1;
  const suffix = divisor === 1_000_000 ? "m" : divisor === 1_000 ? "k" : "";
  const number = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 0,
    maximumFractionDigits: divisor === 1 ? 0 : 1,
  }).format(absolute / divisor);

  return `${number}${suffix}`;
}
