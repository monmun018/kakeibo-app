import { getDefaultAuthHandlers } from "../default-handlers";

export async function POST(request: Request) {
  return (await getDefaultAuthHandlers()).register(request);
}
