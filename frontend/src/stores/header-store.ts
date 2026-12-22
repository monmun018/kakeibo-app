import { type ReactNode } from "react";
import { create } from "zustand";

export type HeaderSlotConfig = {
  title?: ReactNode;
  leading?: ReactNode;
  centeredTitle?: boolean;
  controls?: ReactNode;
  actions?: ReactNode;
  stackControlsOnMobile?: boolean;
  hidden?: boolean;
  ownerPath?: string | null;
};

export type HeaderStore = HeaderSlotConfig & {
  setHeader: (config: HeaderSlotConfig) => void;
  clearHeader: (ownerPath?: string | null) => void;
};

export const useHeaderStore = create<HeaderStore>((set) => ({
  title: null,
  leading: null,
  centeredTitle: false,
  controls: null,
  actions: null,
  stackControlsOnMobile: false,
  hidden: false,
  ownerPath: null,
  setHeader: (config) =>
    set({
      title: config.title ?? null,
      leading: config.leading ?? null,
      centeredTitle: config.centeredTitle ?? false,
      controls: config.controls ?? null,
      actions: config.actions ?? null,
      stackControlsOnMobile: config.stackControlsOnMobile ?? false,
      hidden: config.hidden ?? false,
      ownerPath: config.ownerPath ?? null,
    }),
  clearHeader: (ownerPath) =>
    set((state) => {
      // Ignore cleanup from a previous route after the next route has already claimed the header.
      if (ownerPath && state.ownerPath && state.ownerPath !== ownerPath) {
        return state;
      }
      return {
        title: null,
        leading: null,
        centeredTitle: false,
        controls: null,
        actions: null,
        stackControlsOnMobile: false,
        hidden: false,
        ownerPath: null,
      };
    }),
}));
