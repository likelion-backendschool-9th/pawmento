import type { Account } from "../types/account.ts";

/** 세션 부트스트랩 후 보호 화면을 열지, 로그인·동의 화면으로 보낼지 정한다 (#52-S2, #506-S12) */
export function resolveProtectedAccess(
  sessionReady: boolean,
  account: Account | null,
  sessionError = "",
): "loading" | "recovery-required" | "login-required" | "consent-required" | "allowed" {
  if (!sessionReady) return "loading";
  if (sessionError) return "recovery-required";
  if (!account) return "login-required";
  if (account.consentRequired) return "consent-required";
  return "allowed";
}
