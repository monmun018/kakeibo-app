import { renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { usePageHeader } from "../hooks/use-page-header";
import { useHeaderStore } from "../stores/header-store";

describe("Header Store & usePageHeader Hook", () => {
  it("initializes with default empty state", () => {
    const state = useHeaderStore.getState();
    expect(state.title).toBeNull();
    expect(state.controls).toBeNull();
    expect(state.actions).toBeNull();
    expect(state.hidden).toBe(false);
  });

  it("updates header state and clears on unmount", () => {
    const { unmount } = renderHook(() =>
      usePageHeader({
        title: "Test Title",
        controls: "Test Controls",
        actions: "Test Actions",
      }),
    );

    expect(useHeaderStore.getState().title).toBe("Test Title");
    expect(useHeaderStore.getState().controls).toBe("Test Controls");
    expect(useHeaderStore.getState().actions).toBe("Test Actions");

    unmount();

    expect(useHeaderStore.getState().title).toBeNull();
    expect(useHeaderStore.getState().controls).toBeNull();
    expect(useHeaderStore.getState().actions).toBeNull();
  });
});
