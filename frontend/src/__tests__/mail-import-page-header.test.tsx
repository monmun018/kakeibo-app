import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

const usePageHeaderMock = vi.hoisted(() => vi.fn());

vi.mock("../hooks/use-page-header", () => ({ usePageHeader: usePageHeaderMock }));
vi.mock("../components/i18n-provider", () => ({
  useI18n: () => ({ t: (key: string) => key }),
}));
vi.mock("../components/breadcrumb", () => ({
  Breadcrumb: () => <nav aria-label="Breadcrumb" />,
}));
vi.mock("../features/mail-import/MailImportOnboarding", () => ({
  MailImportOnboarding: () => <div>onboarding</div>,
}));
vi.mock("../features/mail-import/MailCandidateQueue", () => ({
  MailCandidateQueue: () => <div>queue</div>,
}));

import MailImportPage from "../app/(protected)/tools/mail-import/page";

describe("Mail Import page header", () => {
  it("uses the shared AppShell header slot like other standard pages", () => {
    render(<MailImportPage />);

    expect(usePageHeaderMock).toHaveBeenCalledWith(
      { title: "mailImport.title" },
      expect.any(Array),
    );
    expect(screen.getByText("onboarding")).toBeInTheDocument();
    expect(screen.getByText("queue")).toBeInTheDocument();
  });
});
