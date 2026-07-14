import { backendFetch } from "../../../../backend/api-client";
import { getSessionStore } from "../../../../auth/redis-session-store";
import { createBffProxy } from "../proxy";

type RouteContext = { params: Promise<{ path: string[] }> };

let defaultProxy: Promise<ReturnType<typeof createBffProxy>> | null = null;

function getDefaultProxy() {
  if (!defaultProxy) {
    defaultProxy = (async () =>
      createBffProxy({
        sessions: await getSessionStore(),
        backendFetch,
        allowedOrigin: process.env.APP_ORIGIN ?? "http://localhost:3000",
        environment: process.env.NODE_ENV ?? "development",
      }))();
  }
  return defaultProxy;
}

async function handle(request: Request, context: RouteContext) {
  const { path } = await context.params;
  return (await getDefaultProxy())(request, path);
}

export const GET = handle;
export const POST = handle;
export const PATCH = handle;
