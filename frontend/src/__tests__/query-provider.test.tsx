import { render, screen } from "@testing-library/react";
import { useQuery } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";
import { QueryProvider } from "../components/query-provider";

function TestConsumer() {
  const { data } = useQuery({
    queryKey: ["test"],
    queryFn: () => Promise.resolve("hello-query"),
  });
  return <div>{data ?? "loading"}</div>;
}

describe("QueryProvider", () => {
  it("provides QueryClient context to consumers", async () => {
    render(
      <QueryProvider>
        <TestConsumer />
      </QueryProvider>,
    );
    expect(screen.getByText("loading")).toBeInTheDocument();
    expect(await screen.findByText("hello-query")).toBeInTheDocument();
  });
});
