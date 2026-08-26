import React from "react";
import {
  type MoneyPrecision,
  formatCompactMoney,
  formatMoney,
  formatSignedMoney,
} from "../../lib/money-format";

export type MoneyTextProps = {
  value: number;
  currency: string;
  locale?: string;
  precision?: MoneyPrecision;
  sign?: "none" | "always" | "auto";
  compact?: boolean;
  className?: string;
};

export function MoneyText({
  value,
  currency,
  locale,
  precision,
  sign,
  compact,
  className,
}: MoneyTextProps) {
  let text: string;
  if (compact) {
    text = formatCompactMoney(value, currency, { locale, precision });
  } else if (sign === "always") {
    text = formatSignedMoney(value, currency, { locale, precision });
  } else {
    text = formatMoney(value, currency, { locale, precision, sign });
  }

  return <span className={className}>{text}</span>;
}
