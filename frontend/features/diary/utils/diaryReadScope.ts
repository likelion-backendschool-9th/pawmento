import { ApiError } from "../../../lib/http/apiClient.ts";
import type { SessionSource } from "../../member/types/account.ts";

/** 값은 공통 영역이 서버 세션·아이 접근을 확인한 뒤 제공한다. 로컬 아이 선택값이 아니다. */
export type DiaryReadContext = {
  source: SessionSource;
  sessionReady: boolean;
  accountId: string | null;
  petReady: boolean;
  petId: string | null;
};
export type DiaryReadReset = "context-changed" | "session-lost" | "pet-access-lost";
type Ticket = {
  owner: symbol;
  generation: number;
  sessionGeneration: number;
  channel: string;
  request: number;
};

/** 목록·상세·달력이 공유할 메모리상의 화면 요청 수명. 업무 데이터·쿠키는 보관하지 않는다. */
export function createDiaryReadScope(initial: DiaryReadContext) {
  const owner = Symbol("diary-read-scope");
  let context = { ...initial };
  let generation = 0;
  let sessionGeneration = 0;
  let blocked = false;
  const requests = new Map<string, number>();
  const listeners = new Set<(reason: DiaryReadReset) => void>();
  const ready = () => !blocked && context.source === "http" && context.sessionReady && context.petReady && Boolean(context.accountId && context.petId);
  function reset(reason: DiaryReadReset) {
    generation++;
    requests.clear();
    for (const listener of listeners) listener(reason);
  }
  function update(next: DiaryReadContext, confirmed: boolean) {
    const changed = Object.keys(context).some((key) => context[key as keyof DiaryReadContext] !== next[key as keyof DiaryReadContext]);
    if (!changed && !confirmed) return;
    if (next.source !== context.source || next.accountId !== context.accountId || next.sessionReady !== context.sessionReady || confirmed)
      sessionGeneration++;
    const wasBlocked = blocked;
    context = { ...next };
    // 아이 변경만으로 접근 차단을 풀지 않는다. 공통의 서버 재확인 결과만 복귀를 허용한다.
    blocked = wasBlocked;
    reset("context-changed");
    if (confirmed) blocked = false;
  }
  const current = (ticket: Ticket) => ticket.owner === owner && ready() && ticket.generation === generation && ticket.sessionGeneration === sessionGeneration && requests.get(ticket.channel) === ticket.request;
  return {
    setContext(next: DiaryReadContext) { update(next, false); },
    /** 자동 재시도가 아닌, 공통 재로그인/현재 접근 재확인 성공 시에만 호출한다. */
    confirmContext(next: DiaryReadContext) { update(next, true); },
    subscribe(listener: (reason: DiaryReadReset) => void) {
      listeners.add(listener);
      return () => { listeners.delete(listener); };
    },
    begin(channel: string): Ticket | null {
      if (!ready()) return null;
      const request = (requests.get(channel) ?? 0) + 1;
      requests.set(channel, request);
      return { owner, generation, sessionGeneration, channel, request };
    },
    isCurrent: current,
    cancel(channel: string) { requests.set(channel, (requests.get(channel) ?? 0) + 1); },
    /** 목록/월 집계의 아이 접근 거절만 전체 차단한다. 개별 첨부 실패에서 추측하지 않는다. */
    reject(ticket: Ticket, cause: unknown, petAccessResponse = false): boolean {
      if (ticket.owner !== owner) return false;
      if (!(cause instanceof ApiError)) return current(ticket);
      if (cause.status === 401 && ticket.sessionGeneration === sessionGeneration) {
        blocked = true;
        reset("session-lost");
        return false;
      }
      if (cause.status === 403 && petAccessResponse && ticket.generation === generation && ticket.sessionGeneration === sessionGeneration) {
        blocked = true;
        reset("pet-access-lost");
        return false;
      }
      return current(ticket);
    },
  };
}
