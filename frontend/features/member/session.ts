// #168 결정 뒤 정리
// 쿠키 세션(HTTP)과 탭 로컬 데모를 한곳에서 섞는다.
// 데모로 시작하면 데모 세션을 쓰고, 가입·로그인이면 HTTP를 쓴다.

import type { ApiClient } from "../../lib/http/apiClient.ts";
import { createMemberApi } from "./api/memberApi.ts";
import type { SocialProvider } from "./oauth.ts";
import type { Account, Credentials, SessionSource, WithdrawalRequest } from "./types/account.ts";
import type { SignUpConsent } from "./consent.ts";
import {
  normalizeEmail,
  validateCredentials,
  validateNewPassword,
  validateNickname,
} from "./utils/input.ts";

type DemoMember = {
  current(): Promise<Account | null>;
  startDemo(input?: { fresh?: boolean; nickname?: string }): Promise<Account>;
  resetPassword(input: Credentials): Promise<void>;
  withdraw(): Promise<void>;
  signInDemoProvider(provider: "google" | "kakao"): Promise<Account>;
  signOut(): Promise<void>;
  update(nickname: string): Promise<Account>;
};

export function createMemberSession(http: ApiClient, demo: DemoMember) {
  const api = createMemberApi(http);
  let source: SessionSource = null;
  let sourceRevision = 0;
  function setSource(next: SessionSource) {
    sourceRevision += 1;
    source = next;
  }

  return {
    current(isCurrent: () => boolean = () => true) {
      if (source === "demo") return demo.current();
      const requestedAt = sourceRevision;
      return api.current().then((account) => {
        // 최초 쿠키 확인이 늦게 도착해 새 데모/로그인 출처를 덮어쓰지 않는다.
        if (!isCurrent() || requestedAt !== sourceRevision) return null;
        if (account) {
          setSource("http");
          return account;
        }
        setSource(null);
        return null;
      });
    },
    signUp(input: Credentials & { nickname: string; confirmation: string; verificationToken?: string; consent?: SignUpConsent }) {
      validateCredentials(input);
      validateNewPassword(input.password);
      validateNickname(input.nickname);
      if (input.password !== input.confirmation)
        throw Error("비밀번호 확인이 일치하지 않아요.");
      return api
        .signUp({
          email: normalizeEmail(input.email),
          password: input.password,
          nickname: input.nickname.trim(),
          verificationToken: input.verificationToken,
          consent: input.consent,
        })
        .then((account) => {
          setSource("http");
          return account;
        });
    },
    signIn(input: Credentials) {
      validateCredentials(input, "sign-in");
      return api
        .signIn({
          ...input,
          email: normalizeEmail(input.email),
        })
        .then((account) => {
          setSource("http");
          return account;
        });
    },
    // 콜백 화면이 state를 확인한 뒤에만 부른다. 실패하면 출처를 바꾸지 않는다 (#339)
    signInSocial(provider: SocialProvider, input: { code: string; state: string; redirectUri: string }) {
      return api.signInSocial(provider, input).then((account) => {
        setSource("http");
        return account;
      });
    },
    // 탈퇴 대기 계정의 복구. 성공하면 그 회원으로 로그인된 것이라 출처를 HTTP로 둔다 (#701-S7)
    restore(restoreKey: string) {
      return api.restore(restoreKey).then((account) => {
        setSource("http");
        return account;
      });
    },
    startDemo(input?: { fresh?: boolean; nickname?: string }) {
      return demo.startDemo(input).then((account) => {
        setSource("demo");
        return account;
      });
    },
    // 체험 화면 전용. 이 탭에서 가입한 데모 계정만 바꾼다
    resetDemoPassword(input: Credentials) {
      validateCredentials(input);
      return demo.resetPassword({ ...input, email: normalizeEmail(input.email) });
    },
    // 메일 인증을 마친 뒤 부른다. 토큰은 화면의 인증 세션이 들고 있다가 넘긴다 (#280-S16)
    async resetPassword(input: Credentials & { confirmation: string; verificationToken: string | null }) {
      validateCredentials(input);
      validateNewPassword(input.password);
      if (input.password !== input.confirmation) throw Error("비밀번호 확인이 일치하지 않아요.");
      if (!input.verificationToken) throw Error("이메일 인증을 먼저 완료해 주세요.");
      await api.resetPassword({
        email: normalizeEmail(input.email),
        verificationToken: input.verificationToken,
        newPassword: input.password,
      });
    },
    // 데모는 탭 안의 계정만 지운다. 서버 회원은 본인 확인 값을 보내고, 204면 서버가 로그인 쿠키를 지웠으므로
    // /auth/logout을 부르지 않고 출처만 비운다 (#701-S2, 계획의 가정)
    withdraw(request?: WithdrawalRequest) {
      if (source === "demo") {
        return demo.withdraw().then(() => {
          setSource(null);
        });
      }
      if (!request) return Promise.reject(Error("본인 확인 값을 입력해 주세요."));
      const requestedAt = sourceRevision;
      return api.withdraw(request).then(() => {
        if (requestedAt === sourceRevision) setSource(null);
      });
    },
    signInDemoProvider(provider: "google" | "kakao") {
      return demo.signInDemoProvider(provider).then((account) => {
        setSource("demo");
        return account;
      });
    },
    signOut() {
      const requestedAt = sourceRevision;
      const pending = source === "demo" ? demo.signOut() : api.signOut();
      return pending.then(() => {
        if (requestedAt !== sourceRevision) return;
        setSource(null);
      });
    },
    update(nickname: string) {
      validateNickname(nickname);
      const trimmed = nickname.trim();
      if (source === "demo") return demo.update(trimmed);
      return api.update(trimmed);
    },
    sessionSource(): SessionSource {
      return source;
    },
  };
}
