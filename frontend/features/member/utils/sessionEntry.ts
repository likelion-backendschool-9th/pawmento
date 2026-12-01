import type { Account, SessionSource } from "../types/account.ts";
import { emptyWorkspace, type Workspace } from "../../shell/types/workspace.ts";

type EntryDependencies = {
  auth: {
    current(): Promise<Account | null>;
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
  let snapshot = {
    account: null as Account | null,
    sessionSource: null as SessionSource,
    sessionReady: false,
    sessionError: "",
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
    publish({ account: null, sessionSource: null, sessionReady: false,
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
    const token = begin();
    try {
      const account = await dependencies.auth.current();
      if (!current(token)) return;
      if (account) await enter(account, token);
      else publish({ sessionReady: true });
    } catch (cause) {
      if (current(token)) publish({ sessionReady: true,
        sessionError: cause instanceof Error ? cause.message : "로그인 상태를 확인하지 못했어요." });
    }
  }
  async function authenticate(account: Account) {
    const token = begin();
    try { await enter(account, token); }
    catch (cause) {
      if (current(token)) publish({ sessionReady: true,
        sessionError: cause instanceof Error ? cause.message : "로그인 상태를 확인하지 못했어요." });
      throw cause;
    }
  }
  return {
    getSnapshot: () => snapshot,
    subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener); }; },
    restore,
    authenticate,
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
    async signOut() {
      const token = begin();
      try { await dependencies.auth.signOut(); }
      catch (cause) {
        if (current(token)) publish({ sessionError: "로그아웃을 확인하지 못했어요. 다시 연결해 주세요." });
        throw cause;
      }
      finally { if (current(token)) publish({ sessionReady: true }); }
    },
  };
}
