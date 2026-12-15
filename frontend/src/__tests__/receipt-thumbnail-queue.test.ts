import { describe, expect, it, vi } from "vitest";
import { withReceiptThumbnailSlot } from "../app/api/bff/receipt-thumbnail";

vi.mock("server-only", () => ({}));

describe("receipt thumbnail queue", () => {
  it("serves a full page of twenty thumbnails with four active jobs at a time", async () => {
    const started: number[] = [];
    const jobs = Array.from({ length: 20 }, () => Promise.withResolvers<Response>());
    const responses = jobs.map((job, index) =>
      withReceiptThumbnailSlot(new AbortController().signal, () => {
        started.push(index);
        return job.promise;
      }),
    );

    await Promise.resolve();
    expect(started).toEqual([0, 1, 2, 3]);
    for (let first = 0; first < jobs.length; first += 4) {
      for (const job of jobs.slice(first, first + 4)) job.resolve(new Response("thumbnail"));
      await Promise.all(responses.slice(first, first + 4));
      const admitted = Math.min(first + 8, jobs.length);
      expect(started).toEqual(Array.from({ length: admitted }, (_, index) => index));
    }
    expect((await Promise.all(responses)).map((response) => response.status)).toEqual(Array(20).fill(200));
  });

  it("bounds waiting requests and frees a queued slot when its client aborts", async () => {
    const controller = new AbortController();
    const job = Promise.withResolvers<Response>();
    const work = vi.fn(() => job.promise);
    const requests = Array.from({ length: 52 }, (_, index) =>
      withReceiptThumbnailSlot(index === 4 ? controller.signal : new AbortController().signal, work),
    );

    try {
      expect(await withReceiptThumbnailSlot(new AbortController().signal, work)).toHaveProperty(
        "status",
        503,
      );
      controller.abort();
      expect((await requests[4]).status).toBe(503);
      expect(work).toHaveBeenCalledTimes(4);
    } finally {
      job.resolve(new Response("thumbnail"));
      await Promise.all(requests);
    }
    expect(work).toHaveBeenCalledTimes(51);
  });
});
