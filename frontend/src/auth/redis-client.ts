import "server-only";

import { createClient, type RedisClientType } from "redis";

let sharedClient: RedisClientType | undefined;

export async function getRedisClient(url: string): Promise<RedisClientType> {
  if (!sharedClient) {
    sharedClient = createClient({ url });
    sharedClient.on("error", (error) => {
      console.error("Redis session client error", error);
    });
  }
  if (!sharedClient.isOpen) await sharedClient.connect();
  return sharedClient;
}

export async function closeRedisClient(): Promise<void> {
  const client = sharedClient;
  sharedClient = undefined;
  if (client?.isOpen) await client.close();
}
