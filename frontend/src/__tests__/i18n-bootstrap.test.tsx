import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { I18nProvider, useI18n } from "../components/i18n-provider";

function LocaleProbe() {
  const { lang, setLang } = useI18n();
  return (
    <div>
      <span data-testid="locale">{lang}</span>
      <button type="button" onClick={() => setLang("ja")}>
        Japanese
      </button>
    </div>
  );
}

describe("server-bootstrapped locale", () => {
  beforeEach(() => {
    localStorage.clear();
    document.cookie = "kakeibo_locale=; Max-Age=0; Path=/";
  });

  it("uses the server locale on the first render instead of an EN effect fallback", () => {
    localStorage.setItem("lang", "en");

    render(
      <I18nProvider initialLocale="vi">
        <LocaleProbe />
      </I18nProvider>,
    );

    expect(screen.getByTestId("locale")).toHaveTextContent("vi");
  });

  it("persists changes in a server-readable locale cookie", async () => {
    render(
      <I18nProvider initialLocale="vi">
        <LocaleProbe />
      </I18nProvider>,
    );

    await userEvent.click(screen.getByRole("button", { name: "Japanese" }));

    expect(screen.getByTestId("locale")).toHaveTextContent("ja");
    expect(document.cookie).toContain("kakeibo_locale=ja");
  });
});
