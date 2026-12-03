import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import type { SocialProvider } from "../oauth.ts";
import type { Account, Credentials } from "../types/account.ts";
import type { ConsentPolicy, SignUpConsent } from "../consent.ts";

type MemberDto = {
  id: number | string;
  email: string;
  nickname: string;
  // 같은 닉네임을 구분하는 숫자 4자리 태그 (#137). 0으로 시작할 수 있어 문자열로 온다
  tag?: string;
  role?: "USER" | "ADMIN";
};

export function createMemberApi(http: ApiClient) {
  async function signIn(input: Credentials) {
    return toAccount(
      await http.post<MemberDto>("/auth/login", {
        email: input.email,
        password: input.password,
      }),
    );
  }

  return {
    async current() {
      try {
        return toAccount(await http.get<MemberDto>("/members/me"));
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 401) return null;
        throw cause;
      }
    },
        async signUp(input: Credentials & { nickname: string; verificationToken?: string; consent?: SignUpConsent }) {
      await http.post<MemberDto>("/auth/signup", {
        email: input.email,
        password: input.password,
        nickname: input.nickname,
        // 가입 인증 토큰. 서버가 확인하기 전(#279 PR 5)에도 함께 보내 두면 머지 순서와 상관없이 가입이 끊기지 않는다
        verificationToken: input.verificationToken,
        // 화면에서 체크한 동의. 없으면 필드를 보내지 않아 동의 없이 가입된다 (#506-S2·S3)
        consent: input.consent,
      });
      return signIn(input);
    },
    // 가입·동의 화면이 보여 줄 동의 항목과 묶음 버전. 로그인 없이 부른다 (#506-S1)
    async consentPolicy() {
      return http.get<ConsentPolicy>("/consents/policy");
    },
    signIn,
    // 제공자가 준 인가 코드로 로그인한다. 처음이면 가입도 함께 되고, 토큰은 응답 쿠키로만 온다 (#339)
    async signInSocial(provider: SocialProvider, input: { code: string; state: string; redirectUri: string }) {
      return toAccount(await http.post<MemberDto>(`/auth/oauth/${provider}`, input));
    },
    async signOut() {
      await http.postEmpty("/auth/logout");
    },
    async update(nickname: string) {
      return toAccount(await http.patch<MemberDto>("/members/me", { nickname }));
    },
    // 이메일 인증 토큰으로 비밀번호를 바꾼다. 204라 돌려받을 값이 없고, 로그인 상태로 만들지 않는다 (#280)
    async resetPassword(input: { email: string; verificationToken: string; newPassword: string }) {
      await http.post<void>("/auth/password-reset", input);
    },
    async withdraw(): Promise<void> {
      throw Error("회원 탈퇴는 아직 서버에 연결되지 않았어요.");
    },
  };
}

function toAccount(dto: MemberDto): Account {
  return {
    id: String(dto.id),
    email: dto.email,
    nickname: dto.nickname,
    // 태그가 있을 때만 칸을 만든다. 없는데 tag: undefined로 두면 계정을 통째로 비교하는 곳과 어긋난다 (#446)
    ...(dto.tag ? { tag: dto.tag } : {}),
    role: dto.role,
  };
}
