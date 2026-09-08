import { describe, it, expect, vi } from "vitest";
import { renderHook, act } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import React from "react";
import { useReceiptEventStream } from "../features/receipts/hooks/useReceiptEventStream";

describe("useReceiptEventStream", () => {
  it("updates query cache when receipt.review-ready event is received", () => {
    const queryClient = new QueryClient();
    queryClient.setQueryData(["receipts", "list"], [{ id: "rcpt-1", status: "PROCESSING" }]);
    const notifyMock = vi.fn();

    const { result } = renderHook(
      () => useReceiptEventStream({ enabled: false, onNotify: notifyMock }),
      { wrapper: ({ children }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider> },
    );

    act(() => {
      result.current.handleIncomingEvent({
        eventId: "1",
        receiptId: "rcpt-1",
        aggregateVersion: 1,
        type: "receipt.review-ready",
        occurredAt: "2026-09-07T12:00:00Z",
        payload: { merchantName: "FamilyMart" },
      });
    });

    const cachedList = queryClient.getQueryData<any[]>(["receipts", "list"]);
    expect(cachedList?.[0].status).toBe("REVIEW_READY");
    expect(notifyMock).toHaveBeenCalledWith("Hóa đơn đã sẵn sàng để kiểm tra");
  });
});
