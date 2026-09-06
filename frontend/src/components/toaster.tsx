"use client";

import { AlertCircle, AlertTriangle, Check, Info } from "lucide-react";
import { Toaster as SonnerToaster } from "sonner";

/**
 * Renders the Sonner Toaster configured with Shadow Toast aesthetics.
 */
export function AppToaster() {
  return (
    <SonnerToaster
      position="top-right"
      expand={true}
      richColors={false}
      closeButton={true}
      duration={4000}
      toastOptions={{
        unstyled: true,
        classNames: {
          toast:
            "group pointer-events-auto relative flex w-full items-start gap-3.5 rounded-[22px] p-4 pr-12 transition-all duration-300 sm:w-[380px]",
          title: "text-[15px] font-bold tracking-tight leading-snug",
          description: "text-[13.5px] font-normal leading-relaxed mt-0.5",
          actionButton:
            "mt-2 inline-flex items-center rounded-[10px] px-3 py-1.5 text-[13px] font-semibold transition hover:opacity-90",
          cancelButton:
            "mt-2 inline-flex items-center rounded-[10px] px-3 py-1.5 text-[13px] font-semibold transition opacity-70 hover:opacity-100",
          closeButton:
            "!absolute !top-3.5 !right-3.5 !h-8 !w-8 !rounded-full !bg-white/80 dark:!bg-slate-800/80 !border !border-black/10 dark:!border-white/10 !p-0 !flex !items-center !justify-center !text-current !opacity-80 hover:!opacity-100 hover:scale-105 active:scale-95 transition-all shadow-xs",
          success:
            "bg-[#f0fdf4] border border-[#bbf7d0]/90 text-[#14532d] shadow-[0_16px_40px_-8px_rgba(22,101,52,0.16),0_6px_16px_-4px_rgba(0,0,0,0.04)] dark:bg-[#052e16] dark:border-[#14532d] dark:text-[#bbf7d0] [&_[data-title]]:text-[#14532d] dark:[&_[data-title]]:text-[#bbf7d0] [&_[data-description]]:text-[#166534] dark:[&_[data-description]]:text-[#86efac] [&_[data-button]]:bg-[#16a34a] [&_[data-button]]:text-white",
          error:
            "bg-[#fef2f2] border border-[#fecaca]/90 text-[#7f1d1d] shadow-[0_16px_40px_-8px_rgba(185,28,28,0.16),0_6px_16px_-4px_rgba(0,0,0,0.04)] dark:bg-[#450a0a] dark:border-[#7f1d1d] dark:text-[#fecaca] [&_[data-title]]:text-[#7f1d1d] dark:[&_[data-title]]:text-[#fecaca] [&_[data-description]]:text-[#991b1b] dark:[&_[data-description]]:text-[#fca5a5] [&_[data-button]]:bg-[#dc2626] [&_[data-button]]:text-white",
          warning:
            "bg-[#fffbeb] border border-[#fde68a]/90 text-[#78350f] shadow-[0_16px_40px_-8px_rgba(180,83,9,0.16),0_6px_16px_-4px_rgba(0,0,0,0.04)] dark:bg-[#451a03] dark:border-[#78350f] dark:text-[#fde68a] [&_[data-title]]:text-[#78350f] dark:[&_[data-title]]:text-[#fde68a] [&_[data-description]]:text-[#92400e] dark:[&_[data-description]]:text-[#fcd34d] [&_[data-button]]:bg-[#d97706] [&_[data-button]]:text-white",
          info: "bg-[#f0f9ff] border border-[#bae6fd]/90 text-[#0c4a6e] shadow-[0_16px_40px_-8px_rgba(3,105,161,0.16),0_6px_16px_-4px_rgba(0,0,0,0.04)] dark:bg-[#082f49] dark:border-[#0c4a6e] dark:text-[#bae6fd] [&_[data-title]]:text-[#0c4a6e] dark:[&_[data-title]]:text-[#bae6fd] [&_[data-description]]:text-[#0369a1] dark:[&_[data-description]]:text-[#7dd3fc] [&_[data-button]]:bg-[#0284c7] [&_[data-button]]:text-white",
        },
      }}
      icons={{
        success: (
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#16a34a] text-white shadow-sm">
            <Check className="h-4 w-4 stroke-[3]" />
          </div>
        ),
        error: (
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#dc2626] text-white shadow-sm">
            <AlertCircle className="h-4 w-4 stroke-[2.5]" />
          </div>
        ),
        warning: (
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#d97706] text-white shadow-sm">
            <AlertTriangle className="h-4 w-4 stroke-[2.5]" />
          </div>
        ),
        info: (
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#0284c7] text-white shadow-sm">
            <Info className="h-4 w-4 stroke-[2.5]" />
          </div>
        ),
      }}
    />
  );
}
