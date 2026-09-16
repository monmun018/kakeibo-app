import { expect, test } from "@playwright/test";

test.describe("receipt OCR review acceptance", () => {
  test("opens the inbox through the browser and exposes the upload workflow", async ({ page }) => {
    await page.goto("/tools/receipt-ocr", { waitUntil: "domcontentloaded" });
    await expect(page).toHaveURL(/\/tools\/receipt-ocr/);
    await expect(page.getByText(/hóa đơn|receipt/i).first()).toBeVisible();
    await expect(
      page.getByText(/Kéo thả|chọn.*(ảnh|PDF)|upload/i).first(),
    ).toBeVisible();
  });

  test("keeps persisted evidence anchored to a page and source box", async ({ page }) => {
    test.skip(!process.env.RECEIPT_OCR_RECEIPT_ID, "Set RECEIPT_OCR_RECEIPT_ID for a processed fixture");
    const receiptId = process.env.RECEIPT_OCR_RECEIPT_ID as string;
    const responsePromise = page.waitForResponse(
      (response) => response.url().includes(`/receipts/${receiptId}/draft`) && response.ok(),
    );
    await page.goto(`/tools/receipt-ocr/${receiptId}`, { waitUntil: "domcontentloaded" });
    const response = await responsePromise;
    const payload = await response.json();
    expect(Array.isArray(payload.evidence)).toBe(true);
    for (const evidence of payload.evidence) {
      expect(evidence.pageId).toBeTruthy();
      if (!evidence.boundingBox) continue;
      expect(evidence.boundingBox.ymax).toBeGreaterThan(evidence.boundingBox.ymin);
      expect(evidence.boundingBox.xmax).toBeGreaterThan(evidence.boundingBox.xmin);
      expect(evidence.boundingBox.ymin).toBeGreaterThanOrEqual(0);
      expect(evidence.boundingBox.xmax).toBeLessThanOrEqual(1000);
    }
  });
});
