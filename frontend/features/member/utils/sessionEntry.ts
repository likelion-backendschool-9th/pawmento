import type { Account, SessionSource } from "../types/account.ts";
import { emptyWorkspace, type Workspace } from "../../shell/types/workspace.ts";

type EntryDependencies = {
  auth: {
    current(isCurrent?: () => boolean): Promise<Account | null>;
    sessionSource(): SessionSource;
    signOut(): Promise<void>;
  };
  life: {
    registerMember(input: { id: string; name: string; isAdmin: boolean }): Promise<{ status: string }>;
  };
  workspace: { load(accountId: string): Promise<Workspace> };
};

// React가 구독하는 진입 화면 상태. 서버 업무 데이터나 토큰을 저장하지 않는다.
export function createSessionEntry(dependencies: EntryDependencies) {
  let revision = 0;
  let workspaceRevision = 0;
  let signOutPending = false;
  let snapshot = {
    account: null as Account | null,
    sessionSource: null as SessionSource,
    sessionReady: false,
    sessionError: "",
    sessionGeneration: 0,
    recoveryAction: "session" as "session" | "sign-out",
    state: emptyWorkspace(),
    loading: false,
    error: "",
  };
  const listeners = new Set<() => void>();
  function publish(update: Partial<typeof snapshot>) {
    snapshot = { ...snapshot, ...update };
    listeners.forEach((listener) => listener());
  }
  function begin() {
    workspaceRevision += 1;
    const token = ++revision;
    publish({ sessionGeneration: token, account: null, sessionSource: null, sessionReady: false,
      sessionError: "", state: emptyWorkspace(), loading: false, error: "" });
    return token;
  }
  const current = (token: number) => token === revision;
  async function enter(account: Account, token: number) {
    const source = dependencies.auth.sessionSource();
    if (!source) throw Error("로그인 상태를 다시 확인해 주세요.");
    let state = emptyWorkspace();
    if (source === "demo") {
      const member = await dependencies.life.registerMember({
        id: account.id, name: account.nickname, isAdmin: account.role === "ADMIN",
      });
      if (!current(token)) return;
      if (member.status === "SUSPENDED") {
        await dependencies.auth.signOut();
        throw Error("데모 활동이 제한된 계정이에요.");
      }
      state = await dependencies.workspace.load(account.id);
    }
    if (current(token)) publish({ account, sessionSource: source, state, sessionReady: true });
  }
  async function restore() {
    if (signOutPending) { await signOut().catch(() => undefined); return; }
    const token = begin();
    try {
      const account = await dependencies.auth.current(() => current(token));
      if (!current(token)) return;
      if (account) await enter(account, token);
      else publish({ sessionReady: true });
    } catch (cause) {
      if (current(token)) publish({ sessionReady: true,
        sessionError: cause instanceof Error ? cause.message : "로그인 상태를 확인하지 못했어요." });
    }
  }
  async function authenticate(account: Account) {
    if (signOutPending) throw Error("로그아웃을 먼저 완료해 주세요.");
    const token = begin();
    try { await enter(account, token); }
    catch (cause) {
      if (current(token)) publish({ sessionReady: true,
        sessionError: cause instanceof Error ? cause.message : "로그인 상태를 확인하지 못했어요." });
      throw cause;
    }
  }
  async function signOut() {
    signOutPending = true;
    const token = begin();
    publish({ recoveryAction: "sign-out" });
    try {
      await dependencies.auth.signOut();
      if (current(token)) {
        signOutPending = false;
        publish({ recoveryAction: "session" });
      }
    } catch (cause) {
      if (current(token)) publish({ sessionError: "로그아웃을 완료하지 못했어요. 다시 시도해 주세요." });
      throw cause;
    } finally { if (current(token)) publish({ sessionReady: true }); }
  }
  return {
    getSnapshot: () => snapshot,
    isHttpSessionCurrent(accountId: string, generation: number) {
      return revision === generation && snapshot.sessionGeneration === generation && snapshot.sessionReady && snapshot.sessionSource === "http" && snapshot.account?.id === accountId && !snapshot.sessionError;
    },
    subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener); }; },
    restore,
    authenticate,
    invalidateSession() {
      begin();
      publish({ sessionReady: true });
    },
    // 세션을 다시 시작하지 않고 지금 계정만 다시 읽는다. 위치정보 동의처럼 계정 표시만 바뀔 때 쓴다.
    // begin()을 부르지 않아 보호 화면이 로딩으로 바뀌지 않고, 보던 화면이 다시 마운트되지 않는다 (#629 리뷰)
    async reloadAccount() {
      if (!snapshot.sessionSource || !snapshot.account) return;
      const token = revision;
      const accountId = snapshot.account.id;
      const source = snapshot.sessionSource;
      const stillCurrent = () => current(token) && snapshot.account?.id === accountId && snapshot.sessionSource === source && dependencies.auth.sessionSource() === source;
      const account = await dependencies.auth.current(stillCurrent);
      if (!stillCurrent() || !account || account.id !== accountId) return;
      if (source === "demo") {
        await dependencies.life.registerMember({ id: account.id, name: account.nickname, isAdmin: account.role === "ADMIN" });
      }
      // 갱신 중 로그인·로그아웃 또는 계정 전환이 있었다면 이전 이름을 게시하지 않는다.
      if (stillCurrent()) publish({ account });
    },
    // 이전 effect·계정의 응답이 다음 진입 상태를 게시하지 못하게 한다.
    cancel() { revision += 1; workspaceRevision += 1; },
    async refresh(account = snapshot.account ?? undefined) {
      if (!account || snapshot.sessionSource !== "demo" || account.id !== snapshot.account?.id) return;
      const token = revision;
      const request = ++workspaceRevision;
      const valid = () => current(token) && request === workspaceRevision;
      publish({ loading: true, error: "" });
      try {
        const state = await dependencies.workspace.load(account.id);
        if (valid()) publish({ state });
      } catch (cause) {
        if (valid()) {
          publish({ error: cause instanceof Error ? cause.message : "기록을 불러오지 못했어요." });
          throw cause;
        }
      } finally { if (valid()) publish({ loading: false }); }
    },
    async startDemo(prepare: (isCurrent: () => boolean) => Promise<Account | null>) {
      if (signOutPending) throw Error("로그아웃을 먼저 완료해 주세요.");
      const token = begin();
      try {
        const account = await prepare(() => current(token));
        if (account && current(token)) await enter(account, token);
      } catch (cause) {
        if (current(token)) publish({ sessionReady: true,
          sessionError: cause instanceof Error ? cause.message : "체험을 시작하지 못했어요." });
        throw cause;
      }
    },
    signOut,
  };
}
