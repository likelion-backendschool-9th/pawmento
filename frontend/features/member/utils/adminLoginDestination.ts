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
  // 관리자 하위 주소에서 인증을 다시 시작했으면 그 주소로 돌아간다. `..`·인코딩된 경로는 받지 않는다 (#645-S15, #817 리뷰)
  if (/^\/admin(?:\/[A-Za-z0-9_-]+)*$/.test(pathname)) {
    return destination;
  }
  return "/admin";
}
