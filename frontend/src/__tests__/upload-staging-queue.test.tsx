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

  it("shows preparing, uploading percent, and confirming stage labels distinctly", async () => {
    let releaseUpload!: () => void;
    const waitUpload = new Promise<void>((resolve) => {
      releaseUpload = resolve;
    });
    const onUploadStart = vi.fn().mockImplementation(async (items, _sameReceipt, updateProgress) => {
      updateProgress(items[0].id, {
        status: "uploading",
        stage: "uploading",
        progressPercent: 60,
        loadedBytes: 600_000,
        totalBytes: 1_000_000,
      });
      await waitUpload;
      updateProgress(items[0].id, {
        status: "uploading",
        stage: "confirming",
        progressPercent: 100,
      });
    });

    render(<UploadStagingQueue onUploadStart={onUploadStart} />, { wrapper: I18nProvider });
    const input = document.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(input, {
      target: { files: [new File(["synthetic"], "stage.jpg", { type: "image/jpeg" })] },
    });
    fireEvent.click(screen.getByText("Scan receipts (1)"));

    await waitFor(() => {
      expect(screen.getByText("Uploading… 60%")).toBeInTheDocument();
    });

    releaseUpload();
    await waitFor(() => {
      expect(screen.getByText("Confirming upload…")).toBeInTheDocument();
    });
  });

  it("preserves completed page and exposes per-file Retry on partial multi-page failure", async () => {
    let attempt = 0;
    const onUploadStart = vi.fn().mockImplementation(async (items, _sameReceipt, updateProgress) => {
      attempt++;
      if (attempt === 1) {
        updateProgress(items[0].id, { status: "completed", stage: "completed", progressPercent: 100 });
        updateProgress(items[1].id, {
          status: "failed",
          stage: "failed",
          errorMessage: "Network error. Check your connection and retry.",
        });
        throw new Error("Network error. Check your connection and retry.");
      }
      updateProgress(items[1].id, { status: "completed", stage: "completed", progressPercent: 100 });
    });

    render(
      <UploadStagingQueue
        onUploadStart={onUploadStart}
        capabilities={{
          maxFileBytes: 10 * 1024 * 1024,
          maxPagesPerReceipt: 5,
          maxReceiptsPerBatch: 10,
          supportedMimeTypes: ["image/jpeg"],
        }}
      />,
      { wrapper: I18nProvider },
    );
    const input = document.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(input, {
      target: {
        files: [
          new File(["p1"], "page1.jpg", { type: "image/jpeg" }),
          new File(["p2"], "page2.jpg", { type: "image/jpeg" }),
        ],
      },
    });
    fireEvent.click(screen.getByLabelText("Combine as one receipt"));
    fireEvent.click(screen.getByText("Scan receipts (2)"));

    await waitFor(() => {
      expect(screen.getByText("Uploaded · Queued for OCR")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "Retry this file" })).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: "Retry this file" }));
    await waitFor(() => {
      expect(onUploadStart).toHaveBeenCalledTimes(2);
    });
    const [retryItems, retrySameReceipt] = onUploadStart.mock.calls[1];
    expect(retrySameReceipt).toBe(true);
    expect(retryItems.map((item: { file: File }) => item.file.name)).toEqual(["page1.jpg", "page2.jpg"]);
    await waitFor(() => {
      expect(screen.queryByText("page1.jpg")).not.toBeInTheDocument();
      expect(screen.queryByText("page2.jpg")).not.toBeInTheDocument();
    });
  });

  it("preserves original combined page group on bulk Retry + Scan after partial failure", async () => {
    let attempt = 0;
    const onUploadStart = vi.fn().mockImplementation(async (items, _sameReceipt, updateProgress) => {
      attempt++;
      if (attempt === 1) {
        updateProgress(items[0].id, { status: "completed", stage: "completed", progressPercent: 100 });
        updateProgress(items[1].id, {
          status: "failed",
          stage: "failed",
          errorMessage: "Network error. Check your connection and retry.",
        });
        throw new Error("Network error. Check your connection and retry.");
      }
      updateProgress(items[1].id, { status: "completed", stage: "completed", progressPercent: 100 });
    });

    render(
      <UploadStagingQueue
        onUploadStart={onUploadStart}
        capabilities={{
          maxFileBytes: 10 * 1024 * 1024,
          maxPagesPerReceipt: 5,
          maxReceiptsPerBatch: 10,
          supportedMimeTypes: ["image/jpeg"],
        }}
      />,
      { wrapper: I18nProvider },
    );
    const input = document.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(input, {
      target: {
        files: [
          new File(["p1"], "page1.jpg", { type: "image/jpeg" }),
          new File(["p2"], "page2.jpg", { type: "image/jpeg" }),
        ],
      },
    });
    fireEvent.click(screen.getByLabelText("Combine as one receipt"));
    fireEvent.click(screen.getByText("Scan receipts (2)"));

    await waitFor(() => {
      expect(screen.getByText("Retry failed files (1)")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText("Retry failed files (1)"));
    await waitFor(() => {
      expect(screen.getByText("Scan receipts (1)")).toBeInTheDocument();
    });
    fireEvent.click(screen.getByText("Scan receipts (1)"));

    await waitFor(() => {
      expect(onUploadStart).toHaveBeenCalledTimes(2);
    });
    const [retryItems, retrySameReceipt] = onUploadStart.mock.calls[1];
    expect(retrySameReceipt).toBe(true);
    expect(retryItems.map((item: { file: File }) => item.file.name)).toEqual(["page1.jpg", "page2.jpg"]);
    await waitFor(() => {
      expect(screen.queryByText("page1.jpg")).not.toBeInTheDocument();
      expect(screen.queryByText("page2.jpg")).not.toBeInTheDocument();
    });
  });

  it("resets completed page back to staged when queue composition changes after partial failure", async () => {
    const onUploadStart = vi.fn().mockImplementationOnce(async (items, _sameReceipt, updateProgress) => {
      updateProgress(items[0].id, { status: "completed", stage: "completed", progressPercent: 100 });
      updateProgress(items[1].id, {
        status: "failed",
        stage: "failed",
        errorMessage: "Network error. Check your connection and retry.",
      });
      throw new Error("Network error. Check your connection and retry.");
    });

    render(
      <UploadStagingQueue
        onUploadStart={onUploadStart}
        capabilities={{
          maxFileBytes: 10 * 1024 * 1024,
          maxPagesPerReceipt: 5,
          maxReceiptsPerBatch: 10,
          supportedMimeTypes: ["image/jpeg"],
        }}
      />,
      { wrapper: I18nProvider },
    );
    const input = document.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(input, {
      target: {
        files: [
          new File(["p1"], "page1.jpg", { type: "image/jpeg" }),
          new File(["p2"], "page2.jpg", { type: "image/jpeg" }),
        ],
      },
    });
    fireEvent.click(screen.getByLabelText("Combine as one receipt"));
    fireEvent.click(screen.getByText("Scan receipts (2)"));

    await waitFor(() => {
      expect(screen.getByText("Uploaded · Queued for OCR")).toBeInTheDocument();
    });

    // Unchecking combine changes the upload grouping, so page 1 must be staged again.
    fireEvent.click(screen.getByLabelText("Combine as one receipt"));
    await waitFor(() => {
      expect(screen.queryByText("Uploaded · Queued for OCR")).not.toBeInTheDocument();
      expect(screen.getByText("Scan receipts (1)")).toBeInTheDocument();
    });
  });
});
