import { useState, useRef, useCallback, useEffect } from "react";
import type { ReceiptDraftPatch } from "../model";

export type AutosaveStatus = "SAVED" | "DIRTY" | "SAVING" | "ERROR" | "CONFLICT";

export interface UseReceiptAutosaveOptions {
  receiptId: string;
  initialVersion: number;
  onSave: (patch: ReceiptDraftPatch, version: number) => Promise<{ version: number }>;
  debounceMs?: number;
}

export function useReceiptAutosave({
  receiptId,
  initialVersion,
  onSave,
  debounceMs = 800,
}: UseReceiptAutosaveOptions) {
  const [status, setStatus] = useState<AutosaveStatus>("SAVED");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const versionRef = useRef(initialVersion);
  const debounceTimerRef = useRef<NodeJS.Timeout | null>(null);
  const inFlightRef = useRef<boolean>(false);
  const queuedChangesRef = useRef<ReceiptDraftPatch>({});
  const activePatchRef = useRef<ReceiptDraftPatch>({});

  // Sync version if initialVersion changes
  useEffect(() => {
    versionRef.current = initialVersion;
  }, [initialVersion]);

  const executeSave = useCallback(async () => {
    if (inFlightRef.current) return;

    // Grab queued changes
    const patchToSend = { ...queuedChangesRef.current };
    if (Object.keys(patchToSend).length === 0) {
      setStatus("SAVED");
      return;
    }

    // Reset queued changes and mark in-flight
    queuedChangesRef.current = {};
    activePatchRef.current = patchToSend;
    inFlightRef.current = true;
    setStatus("SAVING");
    setErrorMessage(null);

    try {
      const result = await onSave(patchToSend, versionRef.current);
      if (result && typeof result.version === "number") {
        versionRef.current = result.version;
      }

      inFlightRef.current = false;

      // If more changes arrived while in-flight, save again immediately
      if (Object.keys(queuedChangesRef.current).length > 0) {
        setStatus("DIRTY");
        void executeSave();
      } else {
        setStatus("SAVED");
      }
    } catch (err: any) {
      inFlightRef.current = false;
      // Re-merge unsent changes with failed patch
      queuedChangesRef.current = {
        ...activePatchRef.current,
        ...queuedChangesRef.current,
      };

      if (err?.status === 409 || err?.conflictData) {
        setStatus("CONFLICT");
        setErrorMessage("Xung đột phiên bản: Hóa đơn đã được chỉnh sửa ở tab khác.");
      } else {
        setStatus("ERROR");
        setErrorMessage(err?.message || "Không thể tự động lưu");
      }
    }
  }, [onSave]);

  const scheduleSave = useCallback(
    (patch: ReceiptDraftPatch) => {
      queuedChangesRef.current = {
        ...queuedChangesRef.current,
        ...patch,
      };
      setStatus("DIRTY");

      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }

      debounceTimerRef.current = setTimeout(() => {
        void executeSave();
      }, debounceMs);
    },
    [debounceMs, executeSave],
  );

  const flush = useCallback(async () => {
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = null;
    }
    await executeSave();
  }, [executeSave]);

  useEffect(() => {
    return () => {
      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }
    };
  }, []);

  return {
    status,
    errorMessage,
    version: versionRef.current,
    scheduleSave,
    flush,
  };
}
