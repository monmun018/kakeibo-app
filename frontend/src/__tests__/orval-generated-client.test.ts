import { beforeEach, describe, expect, it, vi } from "vitest";

const { orvalFetch } = vi.hoisted(() => ({ orvalFetch: vi.fn() }));

vi.mock("../lib/orval-fetch", () => ({
  orvalFetch,
}));

import { uploadFile } from "../generated/api/csv-import-controller/csv-import-controller";
import { downloadJob } from "../generated/api/export-controller/export-controller";
import { uploadBinary } from "../generated/api/receipt-ocr-controller/receipt-ocr-controller";
import { preview } from "../generated/api/transaction-import-controller/transaction-import-controller";

function expectMultipartFileCall(file: Blob) {
  expect(orvalFetch).toHaveBeenCalledTimes(1);

  const request = orvalFetch.mock.calls[0][1] as RequestInit;
  expect(request.body).toBeInstanceOf(FormData);
  expect((request.body as FormData).get("file")).toBeInstanceOf(Blob);
  expect(new Headers(request.headers).has("Content-Type")).toBe(false);
}

describe("generated Orval clients", () => {
  beforeEach(() => {
    orvalFetch.mockReset();
    orvalFetch.mockResolvedValue({});
  });

  it("generates CSV upload as multipart FormData", async () => {
    const file = new Blob(["amount,description\n100,Coffee"], { type: "text/csv" });

    await uploadFile({ file });

    expect(orvalFetch).toHaveBeenCalledWith("/import/csv/upload", expect.any(Object));
    expectMultipartFileCall(file);
  });

  it("generates receipt binary upload as multipart FormData", async () => {
    const file = new Blob(["receipt"], { type: "image/png" });

    await uploadBinary("receipt-1", { file });

    expect(orvalFetch).toHaveBeenCalledWith("/receipts/receipt-1/binary", expect.any(Object));
    expectMultipartFileCall(file);
  });

  it("generates PDF preview as multipart FormData", async () => {
    const file = new Blob(["%PDF-1.7"], { type: "application/pdf" });

    await preview({ file });

    expect(orvalFetch).toHaveBeenCalledWith("/transactions/import/pdf/preview", expect.any(Object));
    expectMultipartFileCall(file);
  });

  it("generates export download as a Blob-returning GET", async () => {
    await downloadJob("job-1");

    expect(orvalFetch).toHaveBeenCalledWith("/export/jobs/job-1/download", {
      method: "GET",
    });
  });
});
