import { execFileSync, spawn } from "node:child_process";

const PSQL_BIN = process.env.PSQL_BIN || "/opt/homebrew/opt/postgresql@16/bin/psql";
export const BENCH_PG_URL =
  process.env.BENCH_PG_URL || "postgresql://kakeibo:kakeibo@192.168.0.245:15432/kakeibo";

export function runSql(sql) {
  return execFileSync(PSQL_BIN, [BENCH_PG_URL, "-X", "-q", "-t", "-A", "-c", sql], {
    encoding: "utf8",
  }).trim();
}

export function runSqlJson(sql) {
  const out = runSql(`SELECT COALESCE(json_agg(t), '[]'::json) FROM (${sql}) t`);
  return JSON.parse(out || "[]");
}

function median(values) {
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 0 ? (sorted[mid - 1] + sorted[mid]) / 2 : sorted[mid];
}

async function withPersistentPsql(fn) {
  const child = spawn(PSQL_BIN, [BENCH_PG_URL, "-X", "-q", "-t", "-A"], {
    stdio: ["pipe", "pipe", "pipe"],
  });
  let buffer = "";
  let onLine = null;
  child.stdout.setEncoding("utf8");
  child.stdout.on("data", (chunk) => {
    buffer += chunk;
    let idx;
    while ((idx = buffer.indexOf("\n")) !== -1) {
      const line = buffer.slice(0, idx).trim();
      buffer = buffer.slice(idx + 1);
      if (line && onLine) {
        const resolve = onLine;
        onLine = null;
        resolve(line);
      }
    }
  });

  const query = (sql) =>
    new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error(`psql query timeout: ${sql}`)), 5000);
      onLine = (line) => {
        clearTimeout(timer);
        resolve(line);
      };
      child.stdin.write(`${sql.replace(/\s+/g, " ").trim()};\n`);
    });

  try {
    return await fn(query);
  } finally {
    child.stdin.end();
    child.kill();
  }
}

/**
 * Calibrates local runner Date.now() minus Postgres clock_timestamp() epoch ms
 * over a persistent psql session so TCP/SCRAM handshake does not skew RTT symmetry.
 * Subtracting offsetMs from local Date.now() converts runner timestamps to DB server clock.
 */
export async function calibrateClockOffsetMs(samples = 9) {
  return withPersistentPsql(async (query) => {
    await query("SELECT (EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint");
    const offsets = [];
    const rtts = [];
    for (let i = 0; i < samples; i++) {
      const t0 = Date.now();
      const dbMs = Number(await query("SELECT (EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint"));
      const t1 = Date.now();
      offsets.push((t0 + t1) / 2 - dbMs);
      rtts.push(t1 - t0);
    }
    return {
      offsetMs: Math.round(median(offsets) * 100) / 100,
      psqlRttMedianMs: Math.round(median(rtts) * 100) / 100,
    };
  });
}

export function getUserIdByEmail(email) {
  const escaped = email.replaceAll("'", "''");
  const id = runSql(`SELECT id FROM users WHERE email = '${escaped}' LIMIT 1`);
  return id || null;
}

export function resetUserNotifications(userId) {
  runSql(`
    DELETE FROM notifications WHERE user_id = '${userId}';
    DELETE FROM outbox_events WHERE user_id = '${userId}';
    DELETE FROM export_jobs WHERE user_id = '${userId}';
  `);
}

export function getUnreadNotificationCountFromDb(userId) {
  return Number(
    runSql(`
      SELECT COUNT(*) FROM notifications
      WHERE user_id = '${userId}' AND read_at IS NULL AND dismissed_at IS NULL
    `),
  );
}

export function getExportJobTimestamps(jobId) {
  const rows = runSqlJson(`
    SELECT
      id,
      status,
      (EXTRACT(EPOCH FROM created_at) * 1000)::bigint AS created_ms,
      (EXTRACT(EPOCH FROM completed_at) * 1000)::bigint AS completed_ms
    FROM export_jobs
    WHERE id = '${jobId}'
  `);
  return rows[0] || null;
}

export function getLatestNotificationForExportJob(userId, exportJobId) {
  const rows = runSqlJson(`
    SELECT
      id,
      source_event_id,
      notification_type,
      (EXTRACT(EPOCH FROM created_at) * 1000)::bigint AS created_ms,
      (EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint AS db_now_ms
    FROM notifications
    WHERE user_id = '${userId}'
      AND deduplication_key = 'export-completed:${exportJobId}'
    LIMIT 1
  `);
  return rows[0] || null;
}

export async function waitForNotificationCount(userId, expectedCount, timeoutMs = 30_000) {
  return withPersistentPsql(async (query) => {
    const start = Date.now();
    let firstVisibleDbMs = null;
    while (Date.now() - start < timeoutMs) {
      const raw = await query(`
        SELECT json_build_object(
          'cnt', COUNT(*)::int,
          'db_now_ms', (EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint
        )::text
        FROM notifications
        WHERE user_id = '${userId}' AND dismissed_at IS NULL
      `);
      const row = JSON.parse(raw);
      if (row && Number(row.cnt) >= 1 && firstVisibleDbMs === null) {
        firstVisibleDbMs = Number(row.db_now_ms);
      }
      if (row && Number(row.cnt) >= expectedCount) {
        const lastVisibleDbMs = Number(row.db_now_ms);
        return {
          count: Number(row.cnt),
          firstCommitMs: firstVisibleDbMs ?? lastVisibleDbMs,
          lastCommitMs: lastVisibleDbMs,
        };
      }
      await new Promise((r) => setTimeout(r, 20));
    }
    throw new Error(
      `Timed out waiting for ${expectedCount} notifications for user ${userId}; got ${getUnreadNotificationCountFromDb(userId)}`,
    );
  });
}

export async function waitForExportAndCommit(userId, jobId, timeoutMs = 20_000) {
  return withPersistentPsql(async (query) => {
    const start = Date.now();
    while (Date.now() - start < timeoutMs) {
      const raw = await query(`
        SELECT json_build_object(
          'export_completed_ms', (SELECT (EXTRACT(EPOCH FROM completed_at) * 1000)::bigint FROM export_jobs WHERE id = '${jobId}'),
          'notif_id', (SELECT id::text FROM notifications WHERE user_id = '${userId}' AND deduplication_key = 'export-completed:${jobId}' LIMIT 1),
          'db_now_ms', (EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint
        )::text
      `);
      const row = JSON.parse(raw);
      if (row?.export_completed_ms && row?.notif_id) {
        const exportCompletedMs = Number(row.export_completed_ms);
        const inboxCommitMs = Number(row.db_now_ms);
        return {
          exportCompletedMs,
          inboxCommitMs,
          jobCompletedToInboxCommitMs: Math.max(0, inboxCommitMs - exportCompletedMs),
        };
      }
      await new Promise((r) => setTimeout(r, 20));
    }
    throw new Error(`Timed out waiting for exportJob=${jobId} completion & notification projection`);
  });
}

/**
 * Inserts `count` real ExportJobCompletedV1 outbox events so DomainEventOutboxPublisherJob,
 * RabbitMQ, and NotificationProjectionConsumer commit `count` notifications into Postgres.
 */
export function insertOutboxExportBurst(userId, count) {
  const out = runSql(`
    WITH gen AS (
      SELECT
        uuidv7() AS event_id,
        uuidv7() AS export_job_id,
        clock_timestamp() AS ts,
        g AS seq
      FROM generate_series(1, ${count}) AS g
    ),
    ins AS (
      INSERT INTO outbox_events (
        event_id,
        event_type,
        event_version,
        routing_key,
        aggregate_id,
        user_id,
        payload_json,
        status,
        retry_count,
        created_at,
        updated_at
      )
      SELECT
        gen.event_id,
        'ExportJobCompleted',
        1,
        'export.job.completed.v1',
        gen.export_job_id,
        '${userId}',
        json_build_object(
          'eventId', gen.event_id::text,
          'userId', '${userId}',
          'exportJobId', gen.export_job_id::text,
          'exportType', 'TRANSACTIONS',
          'occurredAt', to_char(gen.ts AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"')
        )::text,
        'PENDING',
        0,
        gen.ts,
        gen.ts
      FROM gen
      RETURNING (EXTRACT(EPOCH FROM created_at) * 1000)::bigint AS created_ms
    )
    SELECT json_build_object(
      'first_ms', MIN(created_ms),
      'last_ms', MAX(created_ms),
      'cnt', COUNT(*)::int
    )::text FROM ins
  `);
  return JSON.parse(out);
}
