import type { DiaryReadFailure } from "../types/DiaryRead.ts";
import type { SessionSource } from "../../member/types/account.ts";

/** 공통 영역이 확인한 세션·서버 아이 상태. 로컬 workspace의 선택값이 아니다. */
export type DiaryReadContext = {
  source: SessionSource;
  sessionReady: boolean;
  accountId: string | null;
  petReady: boolean;
  petId: string | null;
};
export type DiaryReadReset = "context-changed" | "session-lost" | "pet-access-lost";
type PetAccess = { generation: number; blocked: boolean };
type Session = { generation: number; blocked: boolean; pets: Map<string, PetAccess> };
type Ticket = {
  owner: symbol;
  accountId: string;
  petId: string;
  viewGeneration: number;
  sessionGeneration: number;
  accessGeneration: number;
  channel: string;
  request: number;
};

/** 목록·상세·달력이 공유할 메모리상의 요청 수명. 업무 데이터·쿠키는 보관하지 않는다. */
export function createDiaryReadScope(initial: DiaryReadContext) {
  const owner = Symbol("diary-read-scope");
  let context = { ...initial };
  let viewGeneration = 0;
  let nextSession = 0;
  const sessions = new Map<string, Session>();
  const requests = new Map<string, number>();
  const listeners = new Set<(reason: DiaryReadReset, petId?: string) => void>();
  function sessionFor(accountId: string): Session {
    let session = sessions.get(accountId);
    if (!session) {
      session = { generation: ++nextSession, blocked: false, pets: new Map() };
      sessions.set(accountId, session);
    }
    return session;
  }
  function petFor(session: Session, petId: string): PetAccess {
    let pet = session.pets.get(petId);
    if (!pet) { pet = { generation: 0, blocked: false }; session.pets.set(petId, pet); }
    return pet;
  }
  function ready() {
    if (context.source !== "http" || !context.sessionReady || !context.petReady || !context.accountId || !context.petId) return false;
    const session = sessionFor(context.accountId);
    return !session.blocked && !petFor(session, context.petId).blocked;
  }
  function reset(reason: DiaryReadReset, petId?: string) {
    viewGeneration++;
    requests.clear();
    for (const listener of listeners) listener(reason, petId);
  }
  function update(next: DiaryReadContext, force = false) {
    const changed = Object.keys(context).some((key) => context[key as keyof DiaryReadContext] !== next[key as keyof DiaryReadContext]);
    if (!changed && !force) return;
    context = { ...next };
    reset("context-changed");
  }
  function current(ticket: Ticket) {
    if (ticket.owner !== owner || !ready() || ticket.accountId !== context.accountId || ticket.petId !== context.petId) return false;
    const session = sessions.get(ticket.accountId)!;
    return ticket.viewGeneration === viewGeneration && ticket.sessionGeneration === session.generation && ticket.accessGeneration === petFor(session, ticket.petId).generation && requests.get(ticket.channel) === ticket.request;
  }
  return {
    setContext(next: DiaryReadContext) { update(next); },
    /** 현재 아이의 서버 접근 재확인 성공. 세션 세대·401 차단은 건드리지 않는다. */
    confirmPetAccess(next: DiaryReadContext) {
      if (next.source !== "http" || !next.sessionReady || !next.petReady || !next.accountId || !next.petId) return;
      const pet = petFor(sessionFor(next.accountId), next.petId);
      pet.generation++;
      pet.blocked = false;
      update(next, true);
    },
    /** 공통 재로그인/세션 복구 성공 시만 호출한다. 아이별 403 차단은 별도 재확인한다. */
    confirmSession(next: DiaryReadContext) {
      if (next.source !== "http" || !next.sessionReady || !next.accountId) return;
      const session = sessionFor(next.accountId);
      session.generation = ++nextSession;
      session.blocked = false;
      update(next, true);
    },
    subscribe(listener: (reason: DiaryReadReset, petId?: string) => void) {
      listeners.add(listener);
      return () => { listeners.delete(listener); };
    },
    begin(channel: string): Ticket | null {
      if (!ready()) return null;
      const accountId = context.accountId!, petId = context.petId!;
      const session = sessionFor(accountId), pet = petFor(session, petId);
      const request = (requests.get(channel) ?? 0) + 1;
      requests.set(channel, request);
      return { owner, accountId, petId, viewGeneration, sessionGeneration: session.generation, accessGeneration: pet.generation, channel, request };
    },
    isCurrent: current,
    cancel(channel: string) { requests.set(channel, (requests.get(channel) ?? 0) + 1); },
    /** 접근 상실은 화면 세대만으로 버리지 않고 요청 당시의 세션·아이 접근 세대로 판정한다. */
    reject(ticket: Ticket, failure: DiaryReadFailure): boolean {
      if (ticket.owner !== owner) return false;
      const session = sessions.get(ticket.accountId);
      if (!session || ticket.sessionGeneration !== session.generation) return false;
      if (failure === "session-lost") {
        // 첫 401에서 이전 세션 요청을 모두 무효화해 중복 로그인 재진입을 막는다.
        session.generation = ++nextSession;
        session.blocked = true;
        if (context.source === "http" && context.accountId === ticket.accountId) reset("session-lost");
        return false;
      }
      const pet = petFor(session, ticket.petId);
      if (failure === "pet-access-lost" && !session.blocked && ticket.accessGeneration === pet.generation) {
        pet.blocked = true;
        pet.generation++;
        if (context.source === "http" && context.accountId === ticket.accountId && context.petId === ticket.petId) reset("pet-access-lost", ticket.petId);
        return false;
      }
      return current(ticket);
    },
  };
}
