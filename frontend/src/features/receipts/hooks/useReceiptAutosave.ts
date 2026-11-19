import { useOptionalI18n } from "../../../components/i18n-provider";
import { useState, useRef, useCallback, useSyncExternalStore } from "react";
import type { ReceiptDraftPatch } from "../model";

export type AutosaveStatus = "SAVED" | "DIRTY" | "SAVING" | "ERROR" | "CONFLICT";

export interface UseReceiptAutosaveOptions {
  receiptId: string;
  initialVersion: number;
  onSave: (patch: ReceiptDraftPatch, version: number) => Promise<{ version: number }>;
  onAutosaveAck?: (newVersion: number, ackRevision: number) => void;
  debounceMs?: number;
}

export function useReceiptAutosave(options: UseReceiptAutosaveOptions) {
  const { receiptId, initialVersion, onSave, debounceMs = 800 } = options;
  const { t } = useOptionalI18n();
  const [status, setStatus] = useState<AutosaveStatus>("SAVED");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const versionRef = useRef(initialVersion);
  const localRevisionRef = useRef(0);
  const inFlightRevisionRef = useRef(0);
  const debounceTimerRef = useRef<NodeJS.Timeout | null>(null);
  const inFlightPromiseRef = useRef<Promise<{ version: number }> | null>(null);
  const queuedChangesRef = useRef<ReceiptDraftPatch>({});
  const activePatchRef = useRef<ReceiptDraftPatch>({});

  const onAutosaveAckRef = useRef(options.onAutosaveAck);
  onAutosaveAckRef.current = options.onAutosaveAck;

  // Sync version if initialVersion changes, guarding against desyncing dirty snapshots (H01)
  const subscribeVersionSync = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const hasUnsavedChanges =
        Object.keys(queuedChangesRef.current).length > 0 ||
        inFlightPromiseRef.current !== null ||
        status === "DIRTY" ||
        status === "SAVING";

      if (hasUnsavedChanges) {
        if (initialVersion > versionRef.current) {
          setStatus("CONFLICT");
          setErrorMessage(t("receiptOcr.review.conflict"));
        }
        return () => {};
      }

      if (initialVersion > versionRef.current) {
        versionRef.current = initialVersion;
      }
      return () => {};
    },
    [initialVersion, status, t],
  );
  useSyncExternalStore(
    subscribeVersionSync,
    () => null,
    () => null,
  );

  const executeSave = useCallback(async (): Promise<{ version: number }> => {
    // If a save is already in progress, await it first, then save any remaining queued changes
    if (inFlightPromiseRef.current) {
      await inFlightPromiseRef.current;
      if (Object.keys(queuedChangesRef.current).length > 0) {
        return executeSave();
      }
      return { version: versionRef.current };
    }

    // Grab queued changes
    const patchToSend = { ...queuedChangesRef.current };
    if (Object.keys(patchToSend).length === 0) {
      setStatus("SAVED");
      return { version: versionRef.current };
    }

    const currentRevision = localRevisionRef.current;
    inFlightRevisionRef.current = currentRevision;

    // Reset queued changes and mark in-flight
    queuedChangesRef.current = {};
    activePatchRef.current = patchToSend;
    setStatus("SAVING");
    setErrorMessage(null);

    const savePromise = (async () => {
      try {
        const result = await onSave(patchToSend, versionRef.current);
        if (result && typeof result.version === "number") {
          versionRef.current = result.version;
        }

        inFlightPromiseRef.current = null;

        // If more changes arrived while in-flight, save again immediately
        if (Object.keys(queuedChangesRef.current).length > 0) {
          setStatus("DIRTY");
          onAutosaveAckRef.current?.(versionRef.current, currentRevision);
          return await executeSave();
        } else {
          setStatus("SAVED");
          onAutosaveAckRef.current?.(versionRef.current, currentRevision);
          return { version: versionRef.current };
        }
      } catch (err: any) {
        inFlightPromiseRef.current = null;
        // Re-merge unsent changes with failed patch
        queuedChangesRef.current = {
          ...activePatchRef.current,
          ...queuedChangesRef.current,
        };

        if (err?.status === 409 || err?.conflictData) {
          setStatus("CONFLICT");
          setErrorMessage(t("receiptOcr.review.conflict"));
        } else {
          setStatus("ERROR");
          setErrorMessage(t("receiptOcr.review.saveFailed"));
        }
        throw err;
      }
    })();

    inFlightPromiseRef.current = savePromise;
    return savePromise;
  }, [onSave, t]);

  const scheduleSave = useCallback(
    (patch: ReceiptDraftPatch) => {
      localRevisionRef.current += 1;
      queuedChangesRef.current = {
        ...queuedChangesRef.current,
        ...patch,
      };
      setStatus("DIRTY");

      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }

      debounceTimerRef.current = setTimeout(() => {
        executeSave().catch(() => {
          // background errors handled inside executeSave
        });
      }, debounceMs);
    },
    [debounceMs, executeSave],
  );

  const flush = useCallback(async (): Promise<{ version: number }> => {
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = null;
    }
    return executeSave();
  }, [executeSave]);

  const subscribeTimerCleanup = useCallback((onStoreChange: () => void) => {
    void onStoreChange;
    return () => {
      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }
    };
  }, []);
  useSyncExternalStore(
    subscribeTimerCleanup,
    () => null,
    () => null,
  );

  const resetVersion = useCallback((newVersion: number) => {
    versionRef.current = newVersion;
    queuedChangesRef.current = {};
    activePatchRef.current = {};
    localRevisionRef.current = 0;
    inFlightRevisionRef.current = 0;
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = null;
    }
    setStatus("SAVED");
    setErrorMessage(null);
  }, []);

  return {
    status,
    errorMessage,
    version: versionRef.current,
    scheduleSave,
    flush,
    resetVersion,
  };
}
