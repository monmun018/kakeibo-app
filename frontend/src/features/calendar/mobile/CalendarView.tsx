"use client";

import type { ReactNode } from "react";
import type { CalendarViewMode } from "../calendar-helpers";
import {
  CalendarMobileReviewDialog,
  type CalendarMobileReviewDialogProps,
} from "../components/CalendarDialogs";
import {
  CalendarMonthSection,
  CalendarWeekSection,
  type CalendarMonthSectionProps,
  type CalendarWeekSectionProps,
} from "../components/CalendarViews";

export type CalendarMobileViewProps = {
  viewMode: CalendarViewMode;
  monthSectionProps: CalendarMonthSectionProps;
  weekSectionProps: CalendarWeekSectionProps;
  dayDetailNode: ReactNode;
  mobileReviewDialogProps: CalendarMobileReviewDialogProps;
};

/**
 * Mobile-only calendar layout: renders single-column month/week sections and delegates day inspection
 * and editing to the full-height mobile review dialog without desktop side-panel markup.
 */
export function CalendarMobileView({
  viewMode,
  monthSectionProps,
  weekSectionProps,
  dayDetailNode,
  mobileReviewDialogProps,
}: CalendarMobileViewProps) {
  return (
    <>
      {viewMode === "month" ? (
        <CalendarMonthSection {...monthSectionProps} />
      ) : viewMode === "week" ? (
        <CalendarWeekSection {...weekSectionProps} />
      ) : (
        <div className="mx-auto w-full max-w-2xl">{dayDetailNode}</div>
      )}

      <CalendarMobileReviewDialog {...mobileReviewDialogProps} />
    </>
  );
}
