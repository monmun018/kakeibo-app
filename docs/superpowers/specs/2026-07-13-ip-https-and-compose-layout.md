# IP HTTPS and Compose Layout Design

## Goal

Restore production BFF sessions by serving Kakeibo over HTTPS at the runtime
`PUBLIC_HOST`, without requiring a domain, and place all production
Compose configuration under one deployment tree.

## Current State and Root Cause

- The frontend is exposed directly as `http://<public-host>:3000`.
- Production sets `APP_ORIGIN=http://<public-host>:3000`.
- The BFF uses the `__Host-kakeibo_session` cookie with `Secure` enabled in
  production. Browsers do not send that cookie over HTTP.
- The host has OpenSSL but no host-installed Nginx.
- The app Compose project runs from `/opt/kakeibo`, while the observability
  Compose project runs from `/home/opc/dev/kakeibo-app/deploy/observability`.

## Considered Approaches

1. **Containerized Nginx with an OpenSSL certificate for the public IP
   (selected).** This keeps runtime dependencies in Compose, provides a single
   TLS entry point, and avoids installing Nginx directly on AlmaLinux.
2. **Host-installed Nginx.** This is conventional but splits runtime ownership
   between system packages and Compose, contrary to the requested consolidation.
3. **TLS inside the Next.js container.** This couples certificate handling to
   the application image and makes renewal and proxy policy harder to manage.

Because no domain is available, the OpenSSL certificate will not be publicly
trusted. Users may bypass the browser warning, or install the generated private
CA certificate on their devices for stable trusted access.

## Architecture

- Add an `nginx` service to the production Compose project.
- Publish only Nginx on host ports `80` and `443`.
- Bind frontend port `3000` to the Compose network only; Nginx proxies requests
  to `http://frontend:3000`.
- Redirect all port 80 requests to `https://${PUBLIC_HOST}$request_uri`.
- Terminate TLS on port 443 with a certificate whose Subject Alternative Name
  contains the runtime public IP.
- Forward `Host`, `X-Real-IP`, `X-Forwarded-For`, and
  `X-Forwarded-Proto=https` to Next.js.
- Set production `APP_ORIGIN=https://<public-host>` and allow that origin in the
  backend CORS configuration.

## Cache and Proxy Policy

- Do not enable Nginx `proxy_cache` for HTML, React Server Components, BFF,
  authentication, or API responses.
- Preserve Next.js cache headers for hashed `/_next/static/` assets.
- Disable response buffering for streaming responses and preserve WebSocket
  upgrade headers for future compatibility.
- Apply conservative request-body limits and proxy timeouts compatible with
  receipt uploads.

## Security

- Generate the private CA and server private key on the production host; never
  commit private keys or certificates to Git.
- Store certificate material under `/opt/kakeibo/runtime/tls` with restrictive
  permissions and mount it read-only into Nginx.
- Add HSTS only after HTTPS validation. Because the certificate is private,
  initial deployment must avoid trapping clients behind an untrusted endpoint.
- Keep backend, Redis, Loki, Grafana, Alloy, and PostgreSQL off public network
  interfaces. Existing intentionally exposed RabbitMQ ports are outside this
  change and will be documented as a follow-up security concern.

## Deployment Layout

The production host will use this layout:

```text
/opt/kakeibo/
├── docker-compose.prod.yml
├── .env
├── deploy/
│   └── nginx/
│       ├── default.conf.template
│       └── generate-ip-cert.sh
├── observability/
│   ├── docker-compose.yml
│   ├── alloy/
│   ├── grafana/
│   └── loki-config.yml
└── runtime/
    └── tls/
        ├── ca.key
        ├── ca.crt
        ├── server.crt
        └── server.key
```

`ca.key` and `server.key` remain host-only with mode `0600`; they are never
copied back into the repository or included in operator output.

Repository runtime manifests remain at their established checked-in paths:
`docker-compose.prod.yml` for the app and `deploy/observability/docker-compose.yml`
for logs. Nginx assets live under `deploy/nginx`. Jenkins copies all production
runtime assets into the consolidated `/opt/kakeibo` tree on the VM.

The app and observability services remain separate Compose projects during this
change to avoid destroying existing named volumes. Their runtime configuration
shares `/opt/kakeibo`; volume and project names remain stable.

## Rollout and Failure Handling

1. Validate rendered Compose and Nginx configuration locally.
2. Copy configuration to a staging directory on the production host.
3. Generate the CA and IP certificate on the host.
4. Start Nginx while the existing frontend remains reachable on port 3000.
5. Verify TLS, SAN, proxy headers, frontend rendering, login, and BFF cookie.
6. Change `APP_ORIGIN` and CORS, recreate only affected app services, then
   verify authenticated requests.
7. Remove the public frontend port only after HTTPS succeeds.
8. Move observability configuration under `/opt/kakeibo` without recreating its
   persistent volumes.

If HTTPS validation fails, stop Nginx and retain the existing frontend mapping
until the issue is corrected. Certificate files and secrets must never appear
in command output, logs, commits, or documentation.

## Verification

- `docker compose config` succeeds for production and observability stacks.
- `nginx -t` succeeds inside the container.
- Port 80 redirects to the configured `https://${PUBLIC_HOST}` origin.
- The certificate SAN includes the configured public IP address.
- HTTPS proxies the application and sends `X-Forwarded-Proto: https`.
- Login produces `__Host-kakeibo_session` with `Secure`, `HttpOnly`, `Path=/`,
  and no `Domain` attribute.
- Authenticated BFF requests work after page reload.
- Host port 3000 is no longer publicly listening after cutover.
- Existing app and observability containers remain healthy and their persistent
  data is preserved.
