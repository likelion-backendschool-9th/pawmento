import type { Account } from "../types/account.ts";
import { safeReturnTo } from "../consent.ts";

export function adminLoginDestination(account: Pick<Account, "role" | "demo">, returnTo: string) {
  if (account.role !== "ADMIN" || account.demo) return null;

  const destination = safeReturnTo(returnTo);
  const pathname = destination.split(/[?#]/, 1)[0].replace(/\/$/, "");
  // /welcome/join은 실제 계정을 /family/join의 서버 참여 양식으로 보낸다.
  if (pathname === "/welcome/join" || pathname === "/family/join") {
    return destination;
  }
  return "/admin";
}
