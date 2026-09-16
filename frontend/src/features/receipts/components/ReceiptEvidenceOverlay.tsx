"use client";

import React from "react";
import type { ReceiptEvidenceItem } from "../model";

export interface ReceiptEvidenceOverlayProps {
  evidence: ReceiptEvidenceItem[];
  activeField?: string | null;
  currentAssetId?: string;
  currentPageNumber?: number;
  currentPageId?: string;
  onSelectEvidence?: (item: ReceiptEvidenceItem) => void;
}

export function ReceiptEvidenceOverlay({
  evidence,
  activeField,
  currentAssetId,
  currentPageNumber = 1,
  currentPageId,
  onSelectEvidence,
}: ReceiptEvidenceOverlayProps) {
  // Filter evidence strictly matching the active asset, page, and having valid bounding box coords
  const matchingEvidence = evidence.filter((item) => {
    const box = item.boundingBox || (item as any).bounding_box;
    if (!box) return false;
    if (
      typeof box.ymin !== "number" ||
      typeof box.xmin !== "number" ||
      typeof box.ymax !== "number" ||
      typeof box.xmax !== "number"
    ) {
      return false;
    }
    if (
      box.ymin < 0 ||
      box.xmin < 0 ||
      box.ymax > 1000 ||
      box.xmax > 1000 ||
      box.ymax <= box.ymin ||
      box.xmax <= box.xmin
    ) {
      return false;
    }
    if (currentPageId && item.pageId) {
      if (item.pageId !== currentPageId) return false;
    }
    if (currentAssetId && item.assetId) {
      if (item.assetId !== currentAssetId) return false;
    }
    if (currentPageNumber !== undefined && item.pageNumber !== undefined) {
      if (item.pageNumber !== currentPageNumber) return false;
    }
    return true;
  });

  return (
    <div className="absolute inset-0 pointer-events-none overflow-hidden" aria-hidden="true">
      {matchingEvidence.map((item) => {
        const box = item.boundingBox || (item as any).bounding_box;
        const isActive = activeField && item.fieldPath === activeField;
        if (!isActive || !box) {
          return null; // Only render highlight for active field or when needed
        }

        const top = `${box.ymin / 10}%`;
        const left = `${box.xmin / 10}%`;
        const height = `${(box.ymax - box.ymin) / 10}%`;
        const width = `${(box.xmax - box.xmin) / 10}%`;

        return (
          <div
            key={item.id}
            data-testid={`evidence-box-${item.fieldPath}`}
            style={{
              top,
              left,
              height,
              width,
            }}
            className="absolute rounded border-2 border-[var(--color-primary)] bg-[var(--color-primary)]/15 shadow-sm transition-all animate-pulse pointer-events-auto cursor-pointer"
            onClick={() => onSelectEvidence?.(item)}
            title={item.extractedText ? `${item.fieldPath}: ${item.extractedText}` : item.fieldPath}
          >
            {item.extractedText && (
              <span className="absolute -top-5 left-0 px-1.5 py-0.5 rounded text-[10px] font-semibold bg-[var(--color-primary)] text-[var(--color-primary-contrast)] shadow truncate max-w-xs">
                {item.extractedText}
              </span>
            )}
          </div>
        );
      })}
    </div>
  );
}
