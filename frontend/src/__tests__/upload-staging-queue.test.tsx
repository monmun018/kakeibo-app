import React from "react";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";
import { describe, it, expect, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { UploadStagingQueue } from "../features/receipts/components/UploadStagingQueue";

describe("UploadStagingQueue B03 fixes", () => {
  it("marks uploading items as failed and enables removal when onUploadStart throws", async () => {
    const onUploadStart = vi.fn().mockImplementation(async (items, sameReceipt, updateProgress) => {
      // Simulate partial completion then error
      updateProgress(items[0].id, { status: "completed", progressPercent: 100 });
      throw new Error("Network connection dropped");
    });

    render(<UploadStagingQueue onUploadStart={onUploadStart} />, { wrapper: I18nProvider });

    const input = document.querySelector('input[type="file"]') as HTMLInputElement;
    expect(input).toBeInTheDocument();

    const file1 = new File(["dummy1"], "receipt1.jpg", { type: "image/jpeg" });
    const file2 = new File(["dummy2"], "receipt2.jpg", { type: "image/jpeg" });

    fireEvent.change(input, { target: { files: [file1, file2] } });

    expect(screen.getByText("Scan receipts (2)")).toBeInTheDocument();

    const uploadButton = screen.getByText("Scan receipts (2)");
    fireEvent.click(uploadButton);

    await waitFor(() => {
      expect(screen.getByText(/failed to upload/i)).toBeInTheDocument();
    });

    // Completed item (receipt1.jpg) should have been filtered out
    expect(screen.queryByText("receipt1.jpg")).not.toBeInTheDocument();

    const clearButton = screen.getByRole("button", { name: "Remove file" });
    expect(clearButton).not.toBeDisabled();

    // Clicking clear queue empties the queue
    fireEvent.click(clearButton);
    await waitFor(() => {
      expect(screen.queryByText("receipt2.jpg")).not.toBeInTheDocument();
    });
  });
});
