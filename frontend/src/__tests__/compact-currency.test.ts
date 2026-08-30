import { formatCompactCurrency } from "../lib/compact-currency";

describe("formatCompactCurrency", () => {
  describe("JPY", () => {
    it("formats values below 10,000", () => {
      expect(formatCompactCurrency(980, "JPY")).toBe("¥980");
      expect(formatCompactCurrency(4800, "JPY")).toBe("¥4,800");
    });
    
    it("formats values at or above 10,000", () => {
      expect(formatCompactCurrency(10000, "JPY")).toBe("¥1万");
      expect(formatCompactCurrency(48000, "JPY")).toBe("¥4.8万");
      expect(formatCompactCurrency(120000, "JPY")).toBe("¥12万");
    });
    
    it("formats values at or above 100,000,000", () => {
      expect(formatCompactCurrency(100000000, "JPY")).toBe("¥1億");
      expect(formatCompactCurrency(120000000, "JPY")).toBe("¥1.2億");
    });
  });

  describe("VND", () => {
    it("formats values below 1,000", () => {
      expect(formatCompactCurrency(500, "VND")).toBe("500");
      expect(formatCompactCurrency(999, "VND")).toBe("999");
    });
    
    it("formats values at or above 1,000", () => {
      expect(formatCompactCurrency(1000, "VND")).toBe("1K");
      expect(formatCompactCurrency(4800, "VND")).toBe("4.8K");
    });
    
    it("formats values at or above 1,000,000", () => {
      expect(formatCompactCurrency(1000000, "VND")).toBe("1M");
      expect(formatCompactCurrency(1500000, "VND")).toBe("1.5M");
    });

    it("formats values at or above 1,000,000,000", () => {
      expect(formatCompactCurrency(1000000000, "VND")).toBe("1B");
      expect(formatCompactCurrency(1500000000, "VND")).toBe("1.5B");
    });
  });

  describe("USD", () => {
    it("formats values below 1,000", () => {
      expect(formatCompactCurrency(500, "USD")).toBe("$500");
      expect(formatCompactCurrency(980, "USD")).toBe("$980");
    });
    
    it("formats values at or above 1,000", () => {
      expect(formatCompactCurrency(1000, "USD")).toBe("$1K");
      expect(formatCompactCurrency(1500, "USD")).toBe("$1.5K");
      expect(formatCompactCurrency(120000, "USD")).toBe("$120K");
    });
    
    it("formats values at or above 1,000,000", () => {
      expect(formatCompactCurrency(1000000, "USD")).toBe("$1M");
      expect(formatCompactCurrency(2000000, "USD")).toBe("$2M");
    });

    it("formats values at or above 1,000,000,000", () => {
      expect(formatCompactCurrency(1500000000, "USD")).toBe("$1.5B");
    });
  });

  describe("No currency / Unknown currency", () => {
    it("uses generic format", () => {
      expect(formatCompactCurrency(500)).toBe("500");
      expect(formatCompactCurrency(1500)).toBe("1.5K");
      expect(formatCompactCurrency(2000000)).toBe("2M");
      expect(formatCompactCurrency(1500000000)).toBe("1.5B");

      expect(formatCompactCurrency(1500, "EUR")).toBe("1.5K");
    });
  });

  describe("Edge cases", () => {
    it("handles 0", () => {
      expect(formatCompactCurrency(0, "JPY")).toBe("¥0");
      expect(formatCompactCurrency(0, "VND")).toBe("0");
      expect(formatCompactCurrency(0, "USD")).toBe("$0");
      expect(formatCompactCurrency(0)).toBe("0");
    });

    it("uses absolute values (ignores negative signs)", () => {
      expect(formatCompactCurrency(-4800, "JPY")).toBe("¥4,800");
      expect(formatCompactCurrency(-1500, "USD")).toBe("$1.5K");
    });
  });
});
