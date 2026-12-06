import type { Account } from "../types/account.ts";
import { safeReturnTo } from "../consent.ts";

export function adminLoginDestination(account: Pick<Account, "role" | "demo">, returnTo: string) {
  if (account.role !== "ADMIN" || account.demo) return null;

  const destination = safeReturnTo(returnTo);
  const pathname = destination.split(/[?#]/, 1)[0].replace(/\/$/, "");
  if (pathname === "/welcome/join" || pathname === "/family/join"
    || /^\/family\/invite\/[a-zA-Z0-9_-]+$/.test(pathname)) {
    return destination;
  }
  return "/admin";
}
