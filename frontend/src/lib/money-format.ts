export type MoneyPrecision = "currency-default" | "integer" | "two-decimals";

export type MoneyFormatOptions = {
  locale?: string;
  precision?: MoneyPrecision;
  sign?: "none" | "always" | "auto";
};

export type MoneyFractionMode = "two_decimals" | "integer" | "currency_default" | "currency-default";

const MAX_FORMATTER_CACHE_SIZE = 64;
const numberFormatterCache = new Map<string, Intl.NumberFormat>();

function getFormatterCacheKey(locale: string | undefined, options: Intl.NumberFormatOptions): string {
  return [
    locale ?? "",
    options.style ?? "",
    options.currency ?? "",
    options.notation ?? "",
    options.signDisplay ?? "",
    options.minimumFractionDigits ?? "",
    options.maximumFractionDigits ?? "",
  ].join("|");
}

function getNumberFormatter(
  locale: string | undefined,
  options: Intl.NumberFormatOptions,
): Intl.NumberFormat {
  const cacheKey = getFormatterCacheKey(locale, options);
  const cached = numberFormatterCache.get(cacheKey);
  if (cached) {
    numberFormatterCache.delete(cacheKey);
    numberFormatterCache.set(cacheKey, cached);
    return cached;
  }

  const formatter = new Intl.NumberFormat(locale, options);
  if (numberFormatterCache.size >= MAX_FORMATTER_CACHE_SIZE) {
    const oldestKey = numberFormatterCache.keys().next().value;
    if (oldestKey !== undefined) {
      numberFormatterCache.delete(oldestKey);
    }
  }
  numberFormatterCache.set(cacheKey, formatter);
  return formatter;
}

function normalizeCurrency(currency: string): string {
  if (!currency || typeof currency !== "string") {
    return "VND";
  }
  const trimmed = currency.trim().toUpperCase();
  return trimmed || "VND";
}

function resolveIntlOptions(currency: string, options?: MoneyFormatOptions): Intl.NumberFormatOptions {
  const safeCurrency = normalizeCurrency(currency);
  const intlOptions: Intl.NumberFormatOptions = {
    style: "currency",
    currency: safeCurrency,
  };

  const precision = options?.precision ?? "currency-default";
  if (precision === "integer") {
    intlOptions.minimumFractionDigits = 0;
    intlOptions.maximumFractionDigits = 0;
  } else if (precision === "two-decimals") {
    intlOptions.minimumFractionDigits = 2;
    intlOptions.maximumFractionDigits = 2;
  }

  const sign = options?.sign ?? "auto";
  if (sign === "always") {
    intlOptions.signDisplay = "always";
  } else if (sign === "none") {
    intlOptions.signDisplay = "never";
  } else {
    intlOptions.signDisplay = "auto";
  }

  return intlOptions;
}

export function formatMoney(value: number, currency: string, options?: MoneyFormatOptions): string {
  const safeValue = Number.isFinite(Number(value)) ? Number(value) : 0;
  const safeCurrency = normalizeCurrency(currency);
  const intlOptions = resolveIntlOptions(safeCurrency, options);

  try {
    const formatter = getNumberFormatter(options?.locale, intlOptions);
    if (options?.sign === "none") {
      return formatter.format(Math.abs(safeValue));
    }
    return formatter.format(safeValue);
  } catch {
    // Fallback if currency or options invalid in current runtime
    return `${safeValue} ${safeCurrency}`;
  }
}

export function formatSignedMoney(
  value: number,
  currency: string,
  options?: Omit<MoneyFormatOptions, "sign">,
): string {
  const safeValue = Number.isFinite(Number(value)) ? Number(value) : 0;
  if (safeValue === 0) {
    return formatMoney(0, currency, { ...options, sign: "auto" });
  }

  const safeCurrency = normalizeCurrency(currency);
  const intlOptions = resolveIntlOptions(safeCurrency, { ...options, sign: "auto" });
  intlOptions.signDisplay = "exceptZero";

  try {
    return getNumberFormatter(options?.locale, intlOptions).format(safeValue);
  } catch {
    const formatted = formatMoney(Math.abs(safeValue), currency, options);
    return safeValue > 0 ? `+${formatted}` : `-${formatted}`;
  }
}

export function formatCompactMoney(
  value: number,
  currency: string,
  options?: Pick<MoneyFormatOptions, "locale" | "precision">,
): string {
  const safeValue = Number.isFinite(Number(value)) ? Number(value) : 0;
  const safeCurrency = normalizeCurrency(currency);

  try {
    const intlOptions: Intl.NumberFormatOptions = {
      style: "currency",
      currency: safeCurrency,
      notation: "compact",
    };

    const precision = options?.precision ?? "currency-default";
    if (precision === "integer") {
      intlOptions.minimumFractionDigits = 0;
      intlOptions.maximumFractionDigits = 0;
    } else if (precision === "two-decimals") {
      intlOptions.minimumFractionDigits = 2;
      intlOptions.maximumFractionDigits = 2;
    } else if (Math.abs(safeValue) < 1000) {
      const defaultDecimals = getMoneyFractionDigits("currency-default", safeCurrency);
      intlOptions.minimumFractionDigits = defaultDecimals;
      intlOptions.maximumFractionDigits = defaultDecimals;
    }

    return getNumberFormatter(options?.locale, intlOptions).format(safeValue);
  } catch {
    return formatMoney(safeValue, safeCurrency, options);
  }
}

export function formatNumberAmount(
  value: number,
  options?:
    | { locale?: string; precision?: MoneyPrecision | "two_decimals" | "integer" | "currency_default" }
    | MoneyFractionMode
    | MoneyPrecision,
): string {
  const safeValue = Number.isFinite(Number(value)) ? Number(value) : 0;
  const precision = typeof options === "string" ? options : options?.precision;
  const locale = typeof options === "object" ? options?.locale : undefined;
  const intlOptions: Intl.NumberFormatOptions = {};

  if (precision === "integer") {
    intlOptions.minimumFractionDigits = 0;
    intlOptions.maximumFractionDigits = 0;
  } else if (precision === "two-decimals" || precision === "two_decimals") {
    intlOptions.minimumFractionDigits = 2;
    intlOptions.maximumFractionDigits = 2;
  }

  return getNumberFormatter(locale, intlOptions).format(safeValue);
}

export function getMoneyFractionDigits(
  precision: MoneyPrecision | MoneyFractionMode = "currency-default",
  currency?: string,
): number {
  if (precision === "integer") return 0;
  if (precision === "two-decimals" || precision === "two_decimals") return 2;
  if (currency) {
    try {
      const resolved = getNumberFormatter(undefined, {
        style: "currency",
        currency: normalizeCurrency(currency),
      }).resolvedOptions();
      return resolved.maximumFractionDigits ?? 0;
    } catch {
      return 0;
    }
  }
  return 0;
}

export function getMoneyFractionMode(): MoneyFractionMode {
  return "currency_default";
}

export function setMoneyFractionMode(_mode: MoneyFractionMode): void {
  // Pure no-op for backward compatibility
}

export function formatCurrencyAmount(
  value: number,
  currency: string,
  mode?: MoneyFractionMode | MoneyPrecision,
): string {
  const precision: MoneyPrecision =
    mode === "integer"
      ? "integer"
      : mode === "two-decimals" || mode === "two_decimals"
        ? "two-decimals"
        : "currency-default";
  return formatMoney(value, currency, { precision });
}
