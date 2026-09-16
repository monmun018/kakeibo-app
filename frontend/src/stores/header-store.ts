import { type ReactNode } from "react";
import { create } from "zustand";

export type HeaderSlotConfig = {
  title?: ReactNode;
  controls?: ReactNode;
  actions?: ReactNode;
  hidden?: boolean;
};

export type HeaderStore = HeaderSlotConfig & {
  setHeader: (config: HeaderSlotConfig) => void;
  clearHeader: () => void;
};

export const useHeaderStore = create<HeaderStore>((set) => ({
  title: null,
  controls: null,
  actions: null,
  hidden: false,
  setHeader: (config) =>
    set({
      title: config.title ?? null,
      controls: config.controls ?? null,
      actions: config.actions ?? null,
      hidden: config.hidden ?? false,
    }),
  clearHeader: () =>
    set({
      title: null,
      controls: null,
      actions: null,
      hidden: false,
    }),
}));
