"use client";

import type { ComponentProps, ReactNode } from "react";
import { TransactionScopedReviewSurface } from "../../transactions";
import type { CalendarViewMode } from "../calendar-helpers";
import {
  CalendarMonthSection,
  CalendarWeekSection,
  type CalendarMonthSectionProps,
  type CalendarWeekSectionProps,
} from "../components/CalendarViews";

export type CalendarDesktopViewProps = {
  viewMode: CalendarViewMode;
  monthSectionProps: CalendarMonthSectionProps;
  weekSectionProps: CalendarWeekSectionProps;
  dayDetailNode: ReactNode;
  reviewSurfaceProps: ComponentProps<typeof TransactionScopedReviewSurface>;
};

/**
 * PC-only calendar layout: shows the two-column grid with persistent selected-day side panel
 * and the desktop scoped review surface without mounting mobile bottom-sheet dialogs.
 */
export function CalendarDesktopView({
  viewMode,
  monthSectionProps,
  weekSectionProps,
  dayDetailNode,
  reviewSurfaceProps,
}: CalendarDesktopViewProps) {
  return (
    <>
      {viewMode === "month" ? (
        <div
          data-ui="calendar-desktop-layout"
          className="grid grid-cols-[minmax(0,1fr)_minmax(320px,420px)] items-start gap-4"
        >
          <CalendarMonthSection {...monthSectionProps} />

          <div data-ui="calendar-desktop-selected-day">{dayDetailNode}</div>
        </div>
      ) : viewMode === "week" ? (
        <div
          data-ui="calendar-desktop-layout"
          className="grid grid-cols-[minmax(0,1fr)_minmax(320px,420px)] items-start gap-4"
        >
          <CalendarWeekSection {...weekSectionProps} />

          <div data-ui="calendar-desktop-selected-day">{dayDetailNode}</div>
        </div>
      ) : (
        <div className="mx-auto w-full max-w-2xl">{dayDetailNode}</div>
      )}

      <TransactionScopedReviewSurface {...reviewSurfaceProps} />
    </>
  );
}
