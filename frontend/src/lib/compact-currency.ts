// Format numeric part using Intl.NumberFormat to get comma separators
function formatNumber(num: number, useFraction: boolean): string {
  return new Intl.NumberFormat("en-US", {
    minimumFractionDigits: useFraction ? 1 : 0,
    maximumFractionDigits: useFraction ? 1 : 0,
  }).format(num);
}

function formatMetricUnits(absValue: number, prefix: string = ""): string {
  if (absValue < 1000) {
    const rounded = Math.round(absValue);
    if (rounded >= 1000) return `${prefix}1K`;
    return `${prefix}${new Intl.NumberFormat("en-US").format(rounded)}`;
  }
  if (absValue < 1_000_000) {
    const val = absValue / 1000;
    const rounded = Math.round(val * 10) / 10;
    if (rounded >= 1000) return `${prefix}1M`;
    return `${prefix}${formatNumber(rounded, !Number.isInteger(rounded))}K`;
  }
  if (absValue < 1_000_000_000) {
    const val = absValue / 1_000_000;
    const rounded = Math.round(val * 10) / 10;
    if (rounded >= 1000) return `${prefix}1B`;
    return `${prefix}${formatNumber(rounded, !Number.isInteger(rounded))}M`;
  }
  const val = absValue / 1_000_000_000;
  const rounded = Math.round(val * 10) / 10;
  return `${prefix}${formatNumber(rounded, !Number.isInteger(rounded))}B`;
}

export function formatCompactCurrency(value: number, currency?: string): string {
  const absValue = Math.abs(value);
  const isJPY = currency === "JPY";
  const isVND = currency === "VND";
  const isUSD = currency === "USD";

  if (isJPY) {
    if (absValue < 10000) {
      const rounded = Math.round(absValue);
      if (rounded >= 10000) return "¥1万";
      return `¥${formatNumber(rounded, false)}`;
    }
    if (absValue < 100_000_000) {
      const val = absValue / 10000;
      const rounded = Math.round(val * 10) / 10;
      if (rounded >= 10000) return "¥1億";
      return `¥${formatNumber(rounded, !Number.isInteger(rounded))}万`;
    }
    const val = absValue / 100_000_000;
    const rounded = Math.round(val * 10) / 10;
    return `¥${formatNumber(rounded, !Number.isInteger(rounded))}億`;
  }

  if (isVND) {
    return formatMetricUnits(absValue, "");
  }

  if (isUSD) {
    if (absValue < 1000) {
      if (Number.isInteger(absValue)) {
        const rounded = Math.round(absValue);
        if (rounded >= 1000) return "$1K";
        return `$${formatNumber(rounded, false)}`;
      }
      const rounded = Math.round(absValue * 100) / 100;
      if (rounded >= 1000) return "$1K";
      return `$${new Intl.NumberFormat("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(rounded)}`;
    }
    return formatMetricUnits(absValue, "$");
  }

  // Generic case (no currency or unknown)
  return formatMetricUnits(absValue, "");
}

