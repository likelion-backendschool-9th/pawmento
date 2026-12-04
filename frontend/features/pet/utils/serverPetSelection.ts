import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ServerPet, ServerPetState } from "../types/ServerPet.ts";
import type { createPetSelectionHint } from "./petSelectionHint.ts";

type Event = "pet-confirmed" | "pet-access-lost" | "session-lost";
type RefreshResult = "done" | "retry" | "inactive";
/** 서버 확인 결과와 요청 수명만 보관한다. 선택은 업무 권한 검사를 대신하지 않는다. */
export function createServerPetSelection(accountId: string, get: (id: string) => Promise<ServerPet>,
  hint: ReturnType<typeof createPetSelectionHint>, onSessionLost: () => void, isSessionCurrent: () => boolean = () => true, now: () => number = Date.now) {
  let state: ServerPetState = { status: "unselected", pet: null, requestedId: null };
  let active = true, view = 0, session = 0;
  let selected: string | null = null;
  let homeHandoff: { petId: string; session: number; generation: number; expiresAt: number } | null = null;
  const access = new Map<string, number>();
  const listeners = new Set<() => void>();
  const events = new Set<(event: Event, petId: string | null) => void>();
  const refreshWaiters = new Set<(cancelled?: boolean) => void>();
  function publish(next: ServerPetState) {
    state = next;
    listeners.forEach((fn) => fn());
    refreshWaiters.forEach((check) => check());
  }
  function cancel() {
    view++;
    refreshWaiters.forEach((check) => check(true));
  }
  function event(type: Event, petId: string | null) { events.forEach((fn) => fn(type, petId)); }
  function expire() {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return;
    session++; view++; selected = null; homeHandoff = null; hint.clear(accountId);
    publish({ status: "session-lost", pet: null, requestedId: null });
    event("session-lost", null); onSessionLost();
  }
  async function confirm(petId: string, explicit: boolean) {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return false;
    homeHandoff = null;
    const request = ++view, epoch = session, generation = access.get(petId) ?? 0;
    publish({ status: "loading", pet: null, requestedId: petId });
    try {
      const pet = await get(petId);
      if (!active || !isSessionCurrent() || epoch !== session || request !== view) return false;
      access.set(petId, (access.get(petId) ?? 0) + 1);
      selected = pet.id;
      hint.write(accountId, pet.id);
      publish({ status: "ready", pet, requestedId: pet.id });
      event("pet-confirmed", pet.id);
      return true;
    } catch (cause) {
      if (!active || !isSessionCurrent() || epoch !== session) return false;
      // 401은 아이/화면 변경보다 긴 세션 수명으로 처리한다.
      if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") {
        expire();
        return false;
      }
      if (cause instanceof ApplicationError && cause.code === "FORBIDDEN" && (request === view || generation === (access.get(petId) ?? 0))) {
        access.set(petId, (access.get(petId) ?? 0) + 1);
        event("pet-access-lost", petId);
      }
      if (request !== view) return false;
      const status = cause instanceof ApplicationError && cause.code === "FORBIDDEN" ? "forbidden" : cause instanceof ApplicationError && cause.code === "NOT_FOUND" ? "missing" : "error";
      if (status === "forbidden" || status === "missing") { selected = null; hint.clear(accountId); }
      publish({ status: !explicit && (status === "forbidden" || status === "missing") ? "unselected" : status, pet: null, requestedId: petId });
      return false;
    }
  }
  return {
    getSnapshot: () => state,
    expire,
    denyAccess(petId: string) {
      if (!active || !isSessionCurrent() || state.status === "session-lost") return;
      access.set(petId, (access.get(petId) ?? 0) + 1);
      if (selected === petId) selected = null;
      if (homeHandoff?.petId === petId) homeHandoff = null;
      if (hint.read(accountId) === petId) hint.clear(accountId);
      if (state.requestedId === petId) {
        view++;
        publish({ status: "forbidden", pet: null, requestedId: petId });
      }
      event("pet-access-lost", petId);
    },
    subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },
    subscribeAccess(fn: (event: Event, petId: string | null) => void) { events.add(fn); return () => { events.delete(fn); }; },
    confirm: (id: string) => confirm(id, true),
    async refreshIfCurrent(petId: string): Promise<RefreshResult> {
      if (!active || !isSessionCurrent() || state.status === "session-lost") return "inactive";
      if ((selected ?? hint.read(accountId)) !== petId || state.requestedId !== petId) return "done";
      const epoch = session;
      // 포커스 재조회가 먼저 시작한 요청을 대체할 수 있다. 같은 아이의 최신 상태가 확정될 때까지 기다린다.
      return new Promise((resolve) => {
        function finish(result: RefreshResult) {
          refreshWaiters.delete(check);
          resolve(result);
        }
        function check(cancelled = false) {
          if (cancelled || !active || !isSessionCurrent() || session !== epoch) finish("inactive");
          else if (state.requestedId !== petId) finish("done");
          else if (state.status !== "loading") finish(state.status === "error" ? "retry" : "done");
        }
        refreshWaiters.add(check);
        void confirm(petId, false).then(() => check());
      });
    },
    async confirmForHome(id: string) {
      const confirmed = await confirm(id, true);
      if (!confirmed || !active || !isSessionCurrent() || state.status !== "ready" || state.pet?.id !== id) return false;
      homeHandoff = { petId: id, session, generation: access.get(id)!, expiresAt: now() + 5000 };
      return true;
    },
    resolve(explicitId?: string, enteringHomeFromSelection = false) {
      const handoff = homeHandoff;
      homeHandoff = null;
      // 선택 버튼 직후의 홈 전환 한 번만 이어 쓴다. 포커스·직접 링크·재진입은 재조회한다.
      if (enteringHomeFromSelection && explicitId !== undefined && handoff?.petId === explicitId &&
          active && isSessionCurrent() && handoff.session === session && handoff.generation === access.get(explicitId) &&
          now() < handoff.expiresAt && state.status === "ready" && state.pet?.id === explicitId) return Promise.resolve(true);
      const id = explicitId ?? selected ?? hint.read(accountId);
      if (id !== null) return confirm(id, explicitId !== undefined);
      view++; publish({ status: "unselected", pet: null, requestedId: null });
      return Promise.resolve(false);
    },
    activate() { active = true; },
    cancel,
    dispose(clearHint = true) {
      active = false; session++; cancel(); selected = null; homeHandoff = null;
      if (clearHint) hint.clear(accountId);
    },
  };
}
