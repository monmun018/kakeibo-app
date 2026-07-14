import { getDefaultAuthHandlers } from "../default-handlers";

export async function GET(request: Request) {
  return (await getDefaultAuthHandlers()).sessionExpired(request);
}
