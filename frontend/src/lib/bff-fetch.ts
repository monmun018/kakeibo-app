let redirectStarted = false;
let redirectToLogin = () => window.location.assign("/");

function assertSameOriginPath(path: string) {
  if (!path.startsWith("/") || path.startsWith("//")) {
    throw new TypeError("bffFetch only accepts same-origin paths");
  }
}

export async function bffFetch(path: string, init: RequestInit = {}) {
  assertSameOriginPath(path);
  const headers = new Headers(init.headers);
  if (!headers.has("Accept-Language") && typeof navigator !== "undefined" && navigator.language) {
    headers.set("Accept-Language", navigator.language);
  }

  const response = await fetch(path, {
    ...init,
    credentials: "same-origin",
    headers,
  });

  if (response.status === 401 && !redirectStarted && typeof window !== "undefined") {
    redirectStarted = true;
    redirectToLogin();
  }

  return response;
}

export function __resetBffFetchForTests() {
  if (process.env.NODE_ENV !== "production") {
    redirectStarted = false;
    redirectToLogin = () => window.location.assign("/");
  }
}

export function __setBffRedirectForTests(redirect: () => void) {
  if (process.env.NODE_ENV !== "production") redirectToLogin = redirect;
}
