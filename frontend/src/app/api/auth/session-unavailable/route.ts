import { withPrivateNoStore } from "../shared";

const HTML =
  '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Service temporarily unavailable</title></head><body><main><h1>Service temporarily unavailable</h1><p>We could not verify your session. Please retry shortly.</p></main></body></html>';

export function GET(_request?: Request): Response {
  return withPrivateNoStore(
    new Response(HTML, {
      status: 503,
      headers: { "Content-Type": "text/html; charset=utf-8" },
    }),
  );
}
