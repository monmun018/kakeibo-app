/** @param {Record<string, string | undefined>} environment */
export function requireHttpsAuthOrigin(environment = process.env) {
  if (environment.AUTH_REQUIRE_HTTPS !== "true") return;
  const configured = environment.APP_ORIGIN;
  const origin = configured && URL.canParse(configured) ? new URL(configured) : null;
  if (origin?.protocol !== "https:" || (
    configured !== origin.origin && configured !== `${origin.origin}/`
  )) {
    throw new Error("APP_ORIGIN must be an HTTPS origin when AUTH_REQUIRE_HTTPS is enabled");
  }
}
