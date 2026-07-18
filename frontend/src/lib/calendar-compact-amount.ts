function currencySymbol(locale: string, currency?: string) {
  if (!currency) return "";
  try {
    const symbol = new Intl.NumberFormat(locale, {
      style: "currency",
      currency,
      currencyDisplay: "narrowSymbol",
      maximumFractionDigits: 0,
    })
      .formatToParts(0)
      .find((part) => part.type === "currency")?.value;
    return symbol === "￥" ? "¥" : symbol || "";
  } catch {
    return "";
  }
}

export function formatCalendarCompactAmount(value: number, locale: string, currency?: string) {
  const absolute = Math.abs(Number(value) || 0);
  const divisor = absolute >= 1_000_000 ? 1_000_000 : absolute >= 1_000 ? 1_000 : 1;
  const suffix = divisor === 1_000_000 ? "m" : divisor === 1_000 ? "k" : "";
  const number = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 0,
    maximumFractionDigits: divisor === 1 ? 0 : 1,
  }).format(absolute / divisor);

  return `${currencySymbol(locale, currency)}${number}${suffix}`;
}
