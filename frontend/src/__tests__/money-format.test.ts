import React from "react";
import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  formatCompactMoney,
  formatMoney,
  formatNumberAmount,
  formatSignedMoney,
  getMoneyFractionDigits,
} from "../lib/money-format";
import { MoneyText } from "../components/ui/money-text";

describe("money-format", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe("formatMoney", () => {
    it("formats zero-decimal currencies (JPY, VND) without decimals by default", () => {
      const jpy = formatMoney(5000, "JPY", { locale: "ja-JP" });
      expect(jpy).not.toContain(".00");
      expect(jpy).toMatch(/5,000/);

      const vndEn = formatMoney(5000, "VND", { locale: "en-US" });
      expect(vndEn).not.toContain(".00");
      expect(vndEn).toMatch(/5,000/);

      const vndVi = formatMoney(5000, "VND", { locale: "vi-VN" });
      expect(vndVi).not.toContain(",00");
      expect(vndVi).toMatch(/5\.000/);

      const vndSmall = formatMoney(500, "VND", { locale: "vi-VN" });
      expect(vndSmall).not.toContain(".00");
      expect(vndSmall).not.toContain(",00");
    });

    it("formats decimal currencies (USD, EUR) with standard decimals by default", () => {
      const usd = formatMoney(42.5, "USD", { locale: "en-US" });
      expect(usd).toContain("42.50");

      const eur = formatMoney(42.5, "EUR", { locale: "de-DE" });
      expect(eur).toContain("42,50");
    });

    it("respects explicit precision overrides (integer, two-decimals, currency-default)", () => {
      const usdInteger = formatMoney(42.5, "USD", { locale: "en-US", precision: "integer" });
      expect(usdInteger).not.toContain(".50");
      expect(usdInteger).toContain("43");

      const jpyDecimals = formatMoney(5000, "JPY", {
        locale: "ja-JP",
        precision: "two-decimals",
      });
      expect(jpyDecimals).toContain("5,000.00");

      const vndDefaultEn = formatMoney(5000, "VND", {
        locale: "en-US",
        precision: "currency-default",
      });
      expect(vndDefaultEn).not.toContain(".00");

      const vndDefaultVi = formatMoney(5000, "VND", {
        locale: "vi-VN",
        precision: "currency-default",
      });
      expect(vndDefaultVi).not.toContain(",00");
    });

    it("handles sign option correctly", () => {
      const positiveAlways = formatMoney(1200, "USD", { locale: "en-US", sign: "always" });
      expect(positiveAlways).toMatch(/\+\$1,200\.00|\$ \+1,200\.00/);

      const negativeNone = formatMoney(-1200, "USD", { locale: "en-US", sign: "none" });
      expect(negativeNone).not.toContain("-");
      expect(negativeNone).not.toContain("−");
      expect(negativeNone).toContain("$1,200.00");
    });

    it("is pure and does not access localStorage", () => {
      const getItemSpy = vi.spyOn(Storage.prototype, "getItem");
      const setItemSpy = vi.spyOn(Storage.prototype, "setItem");

      formatMoney(1000, "USD");
      formatMoney(50000, "VND");
      formatMoney(300, "JPY");

      expect(getItemSpy).not.toHaveBeenCalled();
      expect(setItemSpy).not.toHaveBeenCalled();
    });
  });

  describe("formatSignedMoney", () => {
    it("formats negative amounts with a minus sign", () => {
      const negativeJpy = formatSignedMoney(-1200, "JPY", { locale: "ja-JP" });
      expect(negativeJpy).toMatch(/-.*1,200|−.*1,200/);
    });

    it("formats positive amounts with an explicit plus sign", () => {
      const positiveUsd = formatSignedMoney(1200, "USD", { locale: "en-US" });
      expect(positiveUsd).toMatch(/\+.*1,200\.00/);

      const positiveVnd = formatSignedMoney(50000, "VND", { locale: "vi-VN" });
      expect(positiveVnd).toMatch(/\+.*50\.000/);
    });

    it("formats zero without sign", () => {
      const zeroUsd = formatSignedMoney(0, "USD", { locale: "en-US" });
      expect(zeroUsd).not.toContain("+");
      expect(zeroUsd).not.toContain("-");
    });
  });

  describe("formatCompactMoney", () => {
    it("formats large amounts compactly with currency context", () => {
      const compactVnd = formatCompactMoney(5000000, "VND", { locale: "vi-VN" });
      expect(compactVnd).toBeTruthy();
      expect(compactVnd).toMatch(/5/);

      const compactUsd = formatCompactMoney(1500000, "USD", { locale: "en-US" });
      expect(compactUsd).toBeTruthy();
      expect(compactUsd).toMatch(/1\.5M|\$1\.5M/);
    });

    it("preserves currency-default precision for sub-thousand amounts", () => {
      const usdFractional = formatCompactMoney(12.5, "USD", { locale: "en-US" });
      expect(usdFractional).toContain("12.50");

      const eurFractional = formatCompactMoney(12.5, "EUR", { locale: "de-DE" });
      expect(eurFractional).toContain("12,50");

      const jpyInteger = formatCompactMoney(980, "JPY", { locale: "ja-JP" });
      expect(jpyInteger).not.toContain(".00");
      expect(jpyInteger).toMatch(/980/);
    });
  });

  describe("formatNumberAmount", () => {
    it("formats non-money numbers purely", () => {
      const num = formatNumberAmount(1234567.89);
      expect(num).toMatch(/1,234,567\.89|1\.234\.567,89/);
    });
  });

  describe("getMoneyFractionDigits", () => {
    it("returns 0 for zero-decimal currencies and 2 for standard decimal currencies", () => {
      expect(getMoneyFractionDigits("currency-default", "JPY")).toBe(0);
      expect(getMoneyFractionDigits("currency-default", "VND")).toBe(0);
      expect(getMoneyFractionDigits("currency-default", "USD")).toBe(2);
      expect(getMoneyFractionDigits("currency-default", "EUR")).toBe(2);
      expect(getMoneyFractionDigits("integer", "USD")).toBe(0);
      expect(getMoneyFractionDigits("two-decimals", "JPY")).toBe(2);
    });
  });

  describe("MoneyText", () => {
    it("renders currency formatted money into a span element", () => {
      const { container: c1 } = render(
        React.createElement(MoneyText, { value: 5000, currency: "JPY", locale: "ja-JP" }),
      );
      expect(c1.textContent).toMatch(/5,000/);
      expect(c1.textContent).not.toContain(".00");

      const { container: c2 } = render(
        React.createElement(MoneyText, { value: 42.5, currency: "USD", locale: "en-US" }),
      );
      expect(c2.textContent).toContain("42.50");

      const { container: c3 } = render(
        React.createElement(MoneyText, {
          value: -1200,
          currency: "JPY",
          locale: "ja-JP",
          sign: "always",
        }),
      );
      expect(c3.textContent).toMatch(/-.*1,200|−.*1,200/);

      const { container: c4 } = render(
        React.createElement(MoneyText, {
          value: 1500000,
          currency: "USD",
          locale: "en-US",
          compact: true,
        }),
      );
      expect(c4.textContent).toMatch(/1\.5M|\$1\.5M/);
    });
  });

  describe("Call-site contract scenarios", () => {
    it("supports JPY transaction row formatting without decimals", () => {
      const jpyTxn = formatMoney(2500, "JPY", { locale: "ja-JP" });
      expect(jpyTxn).not.toContain(".00");
      expect(jpyTxn).toMatch(/2,500/);
    });

    it("supports VND transaction row formatting without decimals", () => {
      const vndTxn = formatMoney(150000, "VND", { locale: "vi-VN" });
      expect(vndTxn).not.toContain(",00");
      expect(vndTxn).toMatch(/150\.000/);
    });

    it("supports USD amount formatting with standard 2 decimals", () => {
      const usdAmount = formatMoney(99.9, "USD", { locale: "en-US" });
      expect(usdAmount).toContain("99.90");
    });

    it("supports Calendar summary aggregation formatting", () => {
      const calVnd = formatMoney(2000000, "VND", { locale: "vi-VN" });
      expect(calVnd).toMatch(/2\.000\.000/);
    });

    it("supports Dashboard base total formatting", () => {
      const dashTotal = formatMoney(12345678, "VND", { locale: "vi-VN" });
      expect(dashTotal).toMatch(/12\.345\.678/);
    });

    it("supports Import preview amount formatting", () => {
      const previewJpy = formatMoney(-180, "JPY", { locale: "ja-JP" });
      expect(previewJpy).toMatch(/180/);
      expect(previewJpy).not.toContain(".00");
    });

    it("supports Budget input precision derivation", () => {
      expect(getMoneyFractionDigits("currency-default", "VND")).toBe(0);
      expect(getMoneyFractionDigits("currency-default", "JPY")).toBe(0);
      expect(getMoneyFractionDigits("currency-default", "USD")).toBe(2);
    });
  });

  describe("Formatter cache reuse and edge cases", () => {
    it("reuses Intl.NumberFormat instances for identical locale and resolved options", () => {
      const OriginalNumberFormat = Intl.NumberFormat;
      const numberFormatSpy = vi.spyOn(Intl, "NumberFormat").mockImplementation(function (
        locales?: Intl.LocalesArgument,
        options?: Intl.NumberFormatOptions,
      ) {
        return new OriginalNumberFormat(locales, options);
      });

      const first = formatMoney(1250, "CAD", { locale: "en-CA" });
      const second = formatMoney(9800, "CAD", { locale: "en-CA" });
      expect(first).toContain("1,250.00");
      expect(second).toContain("9,800.00");
      expect(numberFormatSpy).toHaveBeenCalledTimes(1);

      // Different precision or sign must not collide with the cached entry
      const integerCad = formatMoney(1250.75, "CAD", {
        locale: "en-CA",
        precision: "integer",
      });
      const signedCad = formatSignedMoney(1250, "CAD", { locale: "en-CA" });
      expect(integerCad).not.toContain(".75");
      expect(signedCad).toContain("+");
      expect(numberFormatSpy).toHaveBeenCalledTimes(3);

      // Repeated signed, compact, fraction-digit, and number-amount calls reuse formatters
      formatSignedMoney(-400, "CAD", { locale: "en-CA" });
      formatCompactMoney(1200000, "CAD", { locale: "en-CA" });
      formatCompactMoney(3500000, "CAD", { locale: "en-CA" });
      getMoneyFractionDigits("currency-default", "CAD");
      getMoneyFractionDigits("currency-default", "CAD");
      formatNumberAmount(1000, { locale: "en-CA", precision: "two-decimals" });
      formatNumberAmount(2500, { locale: "en-CA", precision: "two-decimals" });
      expect(numberFormatSpy).toHaveBeenCalledTimes(6);
    });

    it("evicts least-recently-used formatters when cache capacity is exceeded", () => {
      const OriginalNumberFormat = Intl.NumberFormat;
      const numberFormatSpy = vi.spyOn(Intl, "NumberFormat").mockImplementation(function (
        locales?: Intl.LocalesArgument,
        options?: Intl.NumberFormatOptions,
      ) {
        return new OriginalNumberFormat(locales, options);
      });

      // Touch a target entry twice (second call hits cache), then insert 70 distinct locale entries to exceed bounded capacity (64)
      formatMoney(100, "CHF", { locale: "de-CH" });
      const callsAfterFirstTarget = numberFormatSpy.mock.calls.length;
      formatMoney(200, "CHF", { locale: "de-CH" });
      expect(numberFormatSpy.mock.calls.length).toBe(callsAfterFirstTarget);

      for (let i = 0; i < 70; i += 1) {
        formatNumberAmount(i, { locale: `en-US-x-l${i}`, precision: "integer" });
      }
      const callsAfterFill = numberFormatSpy.mock.calls.length;
      expect(callsAfterFill - callsAfterFirstTarget).toBe(70);

      // Target entry was evicted and is reconstructed accurately on next use
      const chfAgain = formatMoney(250, "CHF", { locale: "de-CH" });
      expect(chfAgain).toContain("250.00");
      expect(numberFormatSpy.mock.calls.length).toBe(callsAfterFill + 1);
    });

    it("preserves edge-case handling for zero, negative zero, non-finite values, and invalid currencies", () => {
      expect(formatMoney(-0, "USD", { locale: "en-US", sign: "none" })).toBe("$0.00");
      expect(formatSignedMoney(-0, "USD", { locale: "en-US" })).toBe("$0.00");
      expect(formatMoney(Number.NaN, "USD", { locale: "en-US" })).toBe("$0.00");
      expect(formatMoney(Number.POSITIVE_INFINITY, "USD", { locale: "en-US" })).toBe("$0.00");
      expect(formatMoney(150, "INVALID_CUR", { locale: "en-US" })).toBe("150 INVALID_CUR");
      expect(getMoneyFractionDigits("currency-default", "INVALID_CUR")).toBe(0);
    });
  });
});
