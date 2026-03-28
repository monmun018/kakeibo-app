import React from "react";
import { render } from "@testing-library/react";
import { I18nProvider } from "../components/i18n-provider";
import LoginPage from "../app/page";

describe("LoginPage", () => {
  it("renders login/register heading and form inputs", () => {
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    expect(view.getByText(/welcome back/i)).toBeInTheDocument();
    expect(view.getByRole("heading", { name: /log in/i })).toBeInTheDocument();
    expect(view.getByLabelText(/^email$/i)).toBeInTheDocument();
    expect(view.getByLabelText(/password/i)).toBeInTheDocument();
    expect(view.getByLabelText(/remember email on this device/i)).toBeInTheDocument();
    expect(view.getByRole("button", { name: /log in/i })).toBeInTheDocument();
  });
});
