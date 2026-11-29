import type { ApiClient } from "../../../lib/http/apiClient.ts";

// 화면은 비밀번호 찾기에 항상 PASSWORD_RESET을 보낸다. 소셜 전용 회원인지는 서버가 정한다 (#280 Q4)
export type VerificationPurpose = "SIGNUP" | "PASSWORD_RESET";

type SentDto = { email: string; expiresInSeconds: number; retryAfterSeconds: number };
type ConfirmedDto = { verificationToken: string; expiresInSeconds: number };

// 인증번호 보내기·확인 (#279, #280).
// 서버 시각(expiresAt)을 기기 시계와 바로 비교하면 기기 시계가 틀릴 때 남은 시간이 틀어진다.
// 서버가 준 "남은 초"를 응답을 받은 순간의 기기 시계에 더해 쓴다
export function createEmailVerificationApi(
  http: ApiClient,
  now: () => number = Date.now,
  purpose: VerificationPurpose = "SIGNUP",
) {
  return {
    async send(email: string) {
      const sent = await http.post<SentDto>("/auth/email-verifications", { email, purpose });
      const received = now();
      return {
        expiresAt: received + sent.expiresInSeconds * 1000,
        resendAt: received + sent.retryAfterSeconds * 1000,
      };
    },
    async confirm(email: string, code: string) {
      const confirmed = await http.post<ConfirmedDto>("/auth/email-verifications/confirm", {
        email,
        purpose,
        code,
      });
      return { token: confirmed.verificationToken, expiresAt: now() + confirmed.expiresInSeconds * 1000 };
    },
  };
}