import "server-only";

import { createClient, type RedisClientType } from "redis";
import { getAuthConfig } from "./config";

let redisClient: RedisClientType | null = null;
let connecting: Promise<RedisClientType> | null = null;

export async function getRedisClient(): Promise<RedisClientType> {
  if (redisClient?.isReady) return redisClient;
  if (connecting) return connecting;

  const { redisUrl } = getAuthConfig();
  if (!redisUrl) throw new Error("REDIS_URL is required to connect to Redis");

  const client = createClient({ url: redisUrl }) as RedisClientType;
  client.on("error", (error) => {
    console.error("Redis session connection error", error);
  });

  connecting = client
    .connect()
    .then(() => {
      redisClient = client;
      return client;
    })
    .finally(() => {
      connecting = null;
    });
  return connecting;
}
