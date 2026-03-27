import React from "react";
import { render, screen } from "@testing-library/react";
import LoginPage from "../app/page";

describe("LoginPage", () => {
  it("renders login/register heading and form inputs", () => {
    render(<LoginPage />);
    expect(screen.getByText(/stay signed in to track, save, and ship faster/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/^email$/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/password/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /sign in/i })).toBeInTheDocument();
  });
});
