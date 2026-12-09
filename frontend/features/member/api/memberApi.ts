import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";
import { isSocialProvider, type SocialProvider } from "../oauth.ts";
import type { Account, Credentials, WithdrawalRequest } from "../types/account.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { locationConsentVersion, type ConsentPolicy, type SignUpConsent } from "../consent.ts";

type SocialAccountsDto = { hasPassword: boolean; socialAccounts: { provider: string; linkedAt: string }[] };

// 내 로그인 방법. 연결된 제공자는 화면이 쓰는 소문자 이름으로 바꾼다 (#927, #109-S5)
export type SocialAccounts = { hasPassword: boolean; linked: SocialProvider[] };

function toSocialAccounts(dto: SocialAccountsDto): SocialAccounts {
  const linked = dto.socialAccounts.map((account) => account.provider.toLowerCase()).filter(isSocialProvider);
  return { hasPassword: dto.hasPassword, linked };
}

type MemberDto = {
  id: number | string;
  email: string;
  nickname: string;
  // 같은 닉네임을 구분하는 숫자 4자리 태그 (#137). 0으로 시작할 수 있어 문자열로 온다
  tag?: string;
  role?: "USER" | "ADMIN";
  // 지금 버전 약관에 동의하지 않았다. 막기가 꺼져 있으면 서버가 늘 false를 준다 (#506-S5)
  consentRequired?: boolean;
  // 지금 버전 위치정보 이용약관에 동의하지 않았다. 막기 설정과 상관없이 준다 (#506-S13)
  locationConsentRequired?: boolean;
  // 비밀번호로 로그인할 수 있는지. 탈퇴의 본인 확인 칸을 고른다 (#701-S3, #769)
  hasPassword?: boolean;
  // 지금 이용 정지면 끝나는 시각과 사유, 아니면 null이다 (#1017-R7)
  suspension?: { endsAt?: unknown; reason?: unknown } | null;
};

// 탈퇴 대기 계정의 로그인(409 WITHDRAWAL_PENDING)이면 본문의 복구 키를 오류에 붙인다. 복구 창이 이 키를 복구 요청에 실어,
// 탭끼리 함께 쓰는 복구 쿠키가 다른 탭의 로그인으로 바뀌어도 창을 연 계정만 복구하게 한다 (#701-S7, #777 리뷰)
function withRestoreKey(cause: unknown): unknown {
  if (cause instanceof ApiError && cause.status === 409 && cause.code === "WITHDRAWAL_PENDING" && typeof cause.body.restoreKey === "string")
    return Object.assign(new ApplicationError("WITHDRAWAL_PENDING", cause.message), {
      restoreKey: cause.body.restoreKey, withdrawnAt: cause.body.withdrawnAt, restoreDeadline: cause.body.restoreDeadline });
  return cause;
}

export function createMemberApi(http: ApiClient) {
  async function signIn(input: Credentials) {
    try {
      return toAccount(
        await http.post<MemberDto>("/auth/login", {
          email: input.email,
          password: input.password,
        }),
      );
    } catch (cause) {
      throw withRestoreKey(cause);
    }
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
    // 동의 화면에서 지금 버전 약관에 동의한다. 가입 때와 같은 묶음 버전과 항목을 보낸다 (#506-S9)
    async agreeConsent(consent: SignUpConsent) {
      await http.post<void>("/members/me/consents", consent);
    },
    // 동의하지 않음. 서버가 쿠키를 지우고, 막 가입한 소셜 회원은 계정을 지운다 (#506-S10).
    // 서버가 JSON 요청만 받으므로 빈 JSON 본문을 보낸다
    async declineConsent() {
      await http.postEmpty("/members/me/consents/decline");
    },
    // 위치 기능을 쓰기 전에 위치정보 이용약관에 동의한다. 정책에서 LOCATION 항목 버전을 읽어 보낸다 (#506-S14)
    async agreeLocationConsent() {
      const version = locationConsentVersion(await http.get<ConsentPolicy>("/consents/policy"));
      if (version === null) throw new ApplicationError("LOCATION_CONSENT_UNAVAILABLE", "위치정보 약관을 불러오지 못했어요.");
      await http.post<void>("/members/me/consents/location", { version });
    },
    signIn,
    // 제공자가 준 인가 코드로 로그인한다. 처음이면 가입도 함께 되고, 토큰은 응답 쿠키로만 온다 (#339)
    async signInSocial(provider: SocialProvider, input: { code: string; state: string; redirectUri: string }) {
      try {
        return toAccount(await http.post<MemberDto>(`/auth/oauth/${provider}`, input));
      } catch (cause) {
        throw withRestoreKey(cause);
      }
    },
    // 로그인이 409 WITHDRAWAL_PENDING이면 받은 복구 쿠키(MEMBER_RESTORE, HttpOnly)와, 그 안내 본문의 복구 키로 계정을 되살리고 로그인한다.
    // 키가 지금 쿠키의 것이 아니면(다른 탭에서 다른 계정의 안내를 받음) 서버가 403으로 거절한다 (#155-S10, #701-S7)
    // 403(복구 쿠키 없음·만료·이미 씀, 마감 지남, 다른 로그인 시도의 쿠키)은 다시 로그인해야 하는 실패라 RESTORE_NOT_ALLOWED로 알린다 (#701-S8)
    async restore(restoreKey: string) {
      try {
        return toAccount(await http.post<MemberDto>("/auth/restore", { restoreKey }));
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 403)
          throw new ApplicationError("RESTORE_NOT_ALLOWED", "복구할 수 없어요. 다시 로그인해 주세요.");
        throw cause;
      }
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
    // 내 로그인 방법 목록 (#927, #109-S5)
    async socialAccounts(): Promise<SocialAccounts> {
      return toSocialAccounts(await http.get<SocialAccountsDto>("/members/me/social-accounts"));
    },
    // 연결 시작. 서버가 준 state를 제공자 인가 주소에 싣는다. 브라우저 확인값은 SOCIAL_LINK 쿠키로 온다 (#109-R4)
    async startSocialLink(provider: SocialProvider): Promise<string> {
      return (await http.post<{ state: string }>(`/members/me/social-accounts/${provider}/link-state`)).state;
    },
    // 연결 완료. 제공자가 거절하면 401, 연결 요청 확인이 안 맞으면 403이다. 로그인 만료가 아니라 다시 연결할 일이라
    // SOCIAL_LINK_RETRY로 알린다. 다른 계정에 이미 연결된 계정(409)은 서버 문구를 그대로 둔다 (#109-S10·S17·S20)
    async linkSocial(provider: SocialProvider, input: { code: string; state: string; redirectUri: string }): Promise<SocialAccounts> {
      try {
        return toSocialAccounts(await http.post<SocialAccountsDto>(`/members/me/social-accounts/${provider}`, input));
      } catch (cause) {
        if (cause instanceof ApiError && (cause.status === 401 || cause.status === 403))
          throw new ApplicationError("SOCIAL_LINK_RETRY", "연결하지 못했어요. 다시 연결해 주세요.");
        throw cause;
      }
    },
    // 연결 해제. 본문은 없지만 서버가 JSON 형식을 요구해 빈 객체를 보낸다. 마지막 로그인 방법이면 409다 (#109-S12·S13)
    async unlinkSocial(provider: SocialProvider): Promise<void> {
      await http.delete(`/members/me/social-accounts/${provider}`, {});
    },
    // 본인 확인 값(비밀번호, 소셜로만 가입했으면 가입 이메일)으로 탈퇴한다. 204면 서버가 로그인 쿠키를 이미 지웠다 (#155-S1·S27, #701-S2·S3).
    // 400·409는 서버가 탈퇴를 거절한 것이라 WITHDRAWAL_REJECTED로 알린다. 그 밖의 실패(네트워크·401·5xx)는 탈퇴됐는지 알 수 없어 그대로 던진다 (#701-S4·S5)
    // 창을 연 회원의 id를 함께 보내, 다른 탭에서 계정이 바뀌었으면 서버가 403으로 거절한다. WITHDRAWAL_ACCOUNT_CHANGED로 알린다 (#155-S27, #798 리뷰)
    async withdraw({ memberId, confirmation }: WithdrawalRequest): Promise<void> {
      try {
        await http.delete("/members/me", { memberId: Number(memberId), ...confirmation });
      } catch (cause) {
        if (cause instanceof ApiError && (cause.status === 400 || cause.status === 409))
          throw new ApplicationError("WITHDRAWAL_REJECTED", cause.message);
        if (cause instanceof ApiError && cause.status === 403 && cause.code === "FORBIDDEN")
          throw new ApplicationError("WITHDRAWAL_ACCOUNT_CHANGED", cause.message);
        throw cause;
      }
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
    // 동의가 필요할 때만 칸을 만든다. false면 계정을 통째로 비교하는 곳과 어긋나지 않게 칸을 두지 않는다 (#446)
    ...(dto.consentRequired ? { consentRequired: true as const } : {}),
    ...(dto.locationConsentRequired ? { locationConsentRequired: true as const } : {}),
    ...(dto.hasPassword === false ? { hasPassword: false as const } : {}),
    // 정지 중일 때만 칸을 만든다. 모양이 다르면 로그인까지 막지 않도록 카드만 보이지 않게 칸을 두지 않는다 (#1017-R7)
    ...(isSuspension(dto.suspension) ? { suspension: { endsAt: dto.suspension.endsAt, reason: dto.suspension.reason } } : {}),
  };
}

function isSuspension(value: MemberDto["suspension"]): value is { endsAt: string; reason: string } {
  return !!value && typeof value === "object" && typeof value.endsAt === "string" && !Number.isNaN(Date.parse(value.endsAt))
    && typeof value.reason === "string" && value.reason.length > 0;
}
