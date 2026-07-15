import { authenticate } from "../shared";

export const POST = (request: Request) => authenticate(request, "register");
