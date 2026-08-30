export function formatCompactCurrency(value: number, currency?: string): string {
  const absValue = Math.abs(value);
  const isJPY = currency === "JPY";
  const isVND = currency === "VND";
  const isUSD = currency === "USD";

  // Format numeric part using Intl.NumberFormat to get comma separators
  const formatNumber = (num: number, useFraction: boolean) => {
    return new Intl.NumberFormat("en-US", {
      minimumFractionDigits: useFraction ? 1 : 0,
      maximumFractionDigits: useFraction ? 1 : 0,
    }).format(num);
  };

  if (isJPY) {
    if (absValue < 10000) {
      return `¥${formatNumber(absValue, false)}`;
    }
    if (absValue < 100000000) {
      const val = absValue / 10000;
      return `¥${formatNumber(val, !Number.isInteger(val))}万`;
    }
    const val = absValue / 100000000;
    return `¥${formatNumber(val, !Number.isInteger(val))}億`;
  }

  if (isVND) {
    if (absValue < 1000) {
      return formatNumber(absValue, false); // No symbol for VND
    }
    if (absValue < 1000000) {
      const val = absValue / 1000;
      return `${formatNumber(val, !Number.isInteger(val))}K`;
    }
    if (absValue < 1000000000) {
      const val = absValue / 1000000;
      return `${formatNumber(val, !Number.isInteger(val))}M`;
    }
    const val = absValue / 1000000000;
    return `${formatNumber(val, !Number.isInteger(val))}B`;
  }

  if (isUSD) {
    if (absValue < 1000) {
      return `$${formatNumber(absValue, false)}`;
    }
    if (absValue < 1000000) {
      const val = absValue / 1000;
      return `$${formatNumber(val, !Number.isInteger(val))}K`;
    }
    if (absValue < 1000000000) {
      const val = absValue / 1000000;
      return `$${formatNumber(val, !Number.isInteger(val))}M`;
    }
    const val = absValue / 1000000000;
    return `$${formatNumber(val, !Number.isInteger(val))}B`;
  }

  // Generic case (no currency or unknown)
  if (absValue < 1000) {
    return formatNumber(absValue, false);
  }
  if (absValue < 1000000) {
    const val = absValue / 1000;
    return `${formatNumber(val, !Number.isInteger(val))}K`;
  }
  if (absValue < 1000000000) {
    const val = absValue / 1000000;
    return `${formatNumber(val, !Number.isInteger(val))}M`;
  }
  const val = absValue / 1000000000;
  return `${formatNumber(val, !Number.isInteger(val))}B`;
}
