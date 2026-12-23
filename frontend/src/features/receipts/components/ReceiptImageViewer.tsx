"use client";

import { ChevronLeft, ChevronRight, Minus, Plus, RotateCcw } from "lucide-react";
import { useRef, useState, type PointerEvent } from "react";
import { useOptionalI18n } from "../../../components/i18n-provider";
import { Button } from "../../../components/ui/button";
import type { ReceiptEvidenceItem } from "../model";
import { ReceiptEvidenceOverlay } from "./ReceiptEvidenceOverlay";

interface ReceiptImageViewerProps {
  imageUrl: string;
  evidence: ReceiptEvidenceItem[];
  activeField?: string | null;
  previewEvidence?: ReceiptEvidenceItem | null;
  currentAssetId?: string;
  currentPageNumber?: number;
  currentPageId?: string;
  totalPages?: number;
  onPageChange?: (pageNumber: number) => void;
  onExpand?: () => void;
  className?: string;
}

export function ReceiptImageViewer({
  imageUrl,
  evidence,
  activeField,
  previewEvidence,
  currentAssetId,
  currentPageNumber = 1,
  currentPageId,
  totalPages = 1,
  onPageChange,
  onExpand,
  className = "",
}: ReceiptImageViewerProps) {
  const { t, lang } = useOptionalI18n();
  const [scale, setScale] = useState(1);
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const drag = useRef<{ x: number; y: number } | null>(null);
  const imageArea = useRef<HTMLDivElement>(null);

  const zoom = (next: number) => {
    setScale(next);
    setPosition({ x: 0, y: 0 });
  };

  const startPan = (event: PointerEvent<HTMLDivElement>) => {
    if (scale <= 1 || !event.isPrimary || event.button !== 0) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    drag.current = { x: event.clientX - position.x, y: event.clientY - position.y };
  };

  const pan = (event: PointerEvent<HTMLDivElement>) => {
    if (!drag.current || !imageArea.current) return;
    const viewport = event.currentTarget;
    const maxX = Math.max(0, (imageArea.current.offsetWidth * scale - viewport.clientWidth) / 2);
    const maxY = Math.max(0, (imageArea.current.offsetHeight * scale - viewport.clientHeight) / 2);
    setPosition({
      x: Math.min(maxX, Math.max(-maxX, event.clientX - drag.current.x)),
      y: Math.min(maxY, Math.max(-maxY, event.clientY - drag.current.y)),
    });
  };

  const iconButton = "h-11 w-11 !px-0";
  return (
    <div
      className={`min-w-0 overflow-hidden rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] ${className}`}
    >
      {(!onExpand || totalPages > 1) && (
        <div className="flex flex-wrap items-center justify-center gap-1 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-1">
          {totalPages > 1 && (
            <div className="flex items-center">
              <Button
                type="button"
                variant="ghost"
                className={iconButton}
                aria-label={t("receiptOcr.viewer.previous")}
                disabled={currentPageNumber <= 1}
                onClick={() => onPageChange?.(currentPageNumber - 1)}
              >
                <ChevronLeft aria-hidden="true" className="size-4" />
              </Button>
              <span className="text-xs tabular-nums">
                {currentPageNumber} / {totalPages}
              </span>
              <Button
                type="button"
                variant="ghost"
                className={iconButton}
                aria-label={t("receiptOcr.viewer.next")}
                disabled={currentPageNumber >= totalPages}
                onClick={() => onPageChange?.(currentPageNumber + 1)}
              >
                <ChevronRight aria-hidden="true" className="size-4" />
              </Button>
            </div>
          )}
          {!onExpand && (
            <>
              <Button
                type="button"
                variant="ghost"
                className={iconButton}
                aria-label={t("receiptOcr.viewer.zoomOut")}
                disabled={scale <= 1}
                onClick={() => zoom(Math.max(scale - 0.25, 1))}
              >
                <Minus aria-hidden="true" className="size-4" />
              </Button>
              <span className="min-w-10 text-center text-xs tabular-nums">
                {new Intl.NumberFormat(lang, { style: "percent" }).format(scale)}
              </span>
              <Button
                type="button"
                variant="ghost"
                className={iconButton}
                aria-label={t("receiptOcr.viewer.zoomIn")}
                disabled={scale >= 3}
                onClick={() => zoom(Math.min(scale + 0.25, 3))}
              >
                <Plus aria-hidden="true" className="size-4" />
              </Button>
              <Button
                type="button"
                variant="ghost"
                className={iconButton}
                aria-label={t("receiptOcr.viewer.reset")}
                disabled={scale === 1}
                onClick={() => zoom(1)}
              >
                <RotateCcw aria-hidden="true" className="size-4" />
              </Button>
            </>
          )}
        </div>
      )}

      <div
        className={`relative flex min-h-36 select-none items-center justify-center overflow-hidden p-3 ${scale > 1 ? "touch-none cursor-grab active:cursor-grabbing" : ""}`}
        onPointerDown={startPan}
        onPointerMove={pan}
        onPointerUp={() => {
          drag.current = null;
        }}
        onPointerCancel={() => {
          drag.current = null;
        }}
        onLostPointerCapture={() => {
          drag.current = null;
        }}
      >
        <div
          ref={imageArea}
          className="relative max-w-full"
          style={{ transform: `translate(${position.x}px, ${position.y}px) scale(${scale})` }}
        >
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={imageUrl}
            alt={t("receiptOcr.viewer.image")}
            loading="lazy"
            draggable={false}
            onClick={onExpand}
            onKeyDown={
              onExpand
                ? (event) => {
                    if (event.key === "Enter" || event.key === " ") {
                      event.preventDefault();
                      onExpand();
                    }
                  }
                : undefined
            }
            role={onExpand ? "button" : undefined}
            tabIndex={onExpand ? 0 : undefined}
            className={`block max-h-[min(66dvh,52rem)] max-w-full rounded object-contain shadow-sm ${onExpand ? "cursor-zoom-in" : ""}`}
          />
          <ReceiptEvidenceOverlay
            evidence={evidence}
            activeField={activeField}
            previewEvidence={previewEvidence}
            currentAssetId={currentAssetId}
            currentPageNumber={currentPageNumber}
            currentPageId={currentPageId}
          />
        </div>
      </div>
    </div>
  );
}
