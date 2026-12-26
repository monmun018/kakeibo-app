import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";

const usePageHeaderMock = vi.hoisted(() => vi.fn());

vi.mock("../hooks/use-page-header", () => ({ usePageHeader: usePageHeaderMock }));
vi.mock("../components/i18n-provider", () => ({
  useI18n: () => ({
    t: (key: string) =>
      ({
        "mailImport.title": "Import from email",
        "mailImport.review": "Review transactions",
        "mailImport.history.title": "Import history",
        "nav.intake": "Inbox",
        "intake.sourcesNav": "Intake sources",
        "intake.tabs.receipts": "Receipts",
        "intake.tabs.email": "Email",
        "intake.tabs.icPdf": "IC PDF",
      })[key] || key,
  }),
}));
vi.mock("../components/breadcrumb", () => ({
  Breadcrumb: () => <nav aria-label="Breadcrumb" />,
}));
vi.mock("../features/mail-import/MailImportOnboarding", () => ({
  MailImportOnboarding: () => <div data-testid="mail-import-onboarding">Onboarding</div>,
}));
vi.mock("../features/mail-import/MailCandidateQueue", () => ({
  MailCandidateQueue: () => <div data-testid="mail-candidate-queue">Candidate Queue</div>,
}));
vi.mock("../features/mail-import/MailImportHistoryScreen", () => ({
  MailImportHistoryScreen: ({ embedded }: { embedded?: boolean }) => (
    <div data-testid="mail-import-history-screen" data-embedded={embedded ? "true" : "false"}>
      History Screen
    </div>
  ),
}));

import MailImportPage from "../app/(protected)/tools/mail-import/page";

describe("MailImportPage", () => {
  it("renders review tab by default with MailCandidateQueue", () => {
    render(<MailImportPage />);

    expect(screen.getByRole("link", { name: "Email" })).toHaveAttribute("aria-current", "page");
    expect(screen.getByTestId("mail-import-onboarding")).toBeInTheDocument();
    expect(screen.getByTestId("mail-candidate-queue")).toBeInTheDocument();
    expect(screen.queryByTestId("mail-import-history-screen")).not.toBeInTheDocument();

    const reviewTab = screen.getByRole("tab", { name: "Review transactions" });
    const historyTab = screen.getByRole("tab", { name: "Import history" });

    expect(reviewTab).toHaveAttribute("aria-selected", "true");
    expect(historyTab).toHaveAttribute("aria-selected", "false");
  });

  it("switches to embedded history when history tab is selected", async () => {
    const user = userEvent.setup();
    render(<MailImportPage />);

    const historyTab = screen.getByRole("tab", { name: "Import history" });
    await user.click(historyTab);

    expect(screen.getByRole("tab", { name: "Review transactions" })).toHaveAttribute(
      "aria-selected",
      "false",
    );
    expect(historyTab).toHaveAttribute("aria-selected", "true");

    expect(screen.queryByTestId("mail-candidate-queue")).not.toBeInTheDocument();
    const historyScreen = screen.getByTestId("mail-import-history-screen");
    expect(historyScreen).toBeInTheDocument();
    expect(historyScreen).toHaveAttribute("data-embedded", "true");
  });

  it("switches back to review tab when review tab is selected", async () => {
    const user = userEvent.setup();
    render(<MailImportPage />);

    const historyTab = screen.getByRole("tab", { name: "Import history" });
    await user.click(historyTab);
    expect(screen.getByTestId("mail-import-history-screen")).toBeInTheDocument();

    const reviewTab = screen.getByRole("tab", { name: "Review transactions" });
    await user.click(reviewTab);
    expect(screen.getByTestId("mail-candidate-queue")).toBeInTheDocument();
    expect(screen.queryByTestId("mail-import-history-screen")).not.toBeInTheDocument();
  });
});
