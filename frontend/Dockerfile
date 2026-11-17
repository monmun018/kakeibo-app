FROM node:24.22.1-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
# React 19 + headlessui has peer warning; allow lockfile resolution
RUN npm ci --legacy-peer-deps

FROM node:24.22.1-alpine AS builder
WORKDIR /app
ARG NEXT_PUBLIC_GOOGLE_CLIENT_ID=
ENV NEXT_PUBLIC_GOOGLE_CLIENT_ID=${NEXT_PUBLIC_GOOGLE_CLIENT_ID}
ENV NEXT_TELEMETRY_DISABLED=1
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN mkdir -p public
RUN npm run build

FROM node:24.22.1-alpine AS runner
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=3000
ENV HOSTNAME=0.0.0.0
ENV NEXT_TELEMETRY_DISABLED=1

RUN addgroup -S nodejs && adduser -S nextjs -G nodejs

COPY --from=builder /app/public ./public
COPY --from=builder /app/.next/static ./.next/static
COPY --from=builder /app/.next/standalone ./

COPY --from=builder /app/src/auth/https-origin.mjs ./https-origin.mjs

USER nextjs

EXPOSE 3000
CMD ["sh", "-c", "node --input-type=module -e 'import { requireHttpsAuthOrigin } from \"./https-origin.mjs\"; requireHttpsAuthOrigin()' && exec node server.js"]
