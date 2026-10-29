"use client";

import { useCallback } from "react";
import { Button } from "../../components/ui/button";

export default function ProtectedError({ error, reset }: { error: Error; reset: () => void }) {
  const attachErrorLog = useCallback(
    (node: HTMLElement | null) => {
      if (node) {
        console.error(error);
      }
    },
    [error],
  );

  return (
    <main
      ref={attachErrorLog}
      className="fixed inset-x-0 bottom-0 top-[72px] overflow-y-auto px-4 pb-6 pt-5 lg:left-[var(--sidebar-width)] lg:px-6 lg:pt-6"
    >
      <section className="app-card mx-auto max-w-[1680px] p-6" role="alert">
        <h2 className="title-lg">This page could not be loaded</h2>
        <p className="mt-2 text-[var(--color-text-muted)]">
          Your session is still active. You can retry this page.
        </p>
        <Button className="mt-5" type="button" onClick={() => reset()}>
          Try again
        </Button>
      </section>
    </main>
  );
}
