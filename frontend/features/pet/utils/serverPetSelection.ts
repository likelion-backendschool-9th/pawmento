import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ServerPet, ServerPetState } from "../types/ServerPet.ts";
import type { createPetSelectionHint } from "./petSelectionHint.ts";
import type { AccountPetSelection } from "../api/petSelectionApi.ts";

type Event = "pet-confirmed" | "pet-access-lost" | "session-lost";
type RefreshResult = "done" | "retry" | "inactive";
/** 계정 공통 마지막 선택(#626). 없으면 브라우저 힌트만으로 복원하던 이전 방식(#400)을 쓴다 */
export type AccountSelectionSource = {
  get: () => Promise<AccountPetSelection>;
  put: (petId: string, version: number) => Promise<AccountPetSelection>;
  list: () => Promise<ServerPet[]>;
};
/** 명시적으로 고른 아이를 계정 선택으로 저장하는 상태. 실패는 현재 화면을 유지한 채 다시 시도할 수 있게 알린다 */
export type SelectionSaveState = { status: "idle" } | { status: "saving" | "failed"; petId: string };
/** 저장이 403·404로 거절된 뒤 남은 아이를 다시 확인한 결과. 0마리면 최초 설정으로, 남았으면 관리에서 고르게 한다 */
export type AccessRecheckState = { status: "idle" | "checking" | "failed" } | { status: "done"; remaining: number };
/** 화면 진입(주소 변경)마다 시작한 확인. pending인 동안 대상 없는 일반 화면은 내용·요청을 열지 않는다(#626-S3) */
export type EntryCheckState = { key: string | null; pending: boolean };
/** 등록·참여 완료 뒤 연결 결과(#626-S4). unsaved는 아이 접근은 확인했지만 계정 선택을 저장하지 못한 상태다 */
export type SetupResult = "saved" | "unconfirmed" | "unsaved";
/** 서버 확인 결과와 요청 수명만 보관한다. 선택은 업무 권한 검사를 대신하지 않는다. */
export function createServerPetSelection(accountId: string, get: (id: string) => Promise<ServerPet>,
  hint: ReturnType<typeof createPetSelectionHint>, onSessionLost: () => void, isSessionCurrent: () => boolean = () => true, now: () => number = Date.now,
  account?: AccountSelectionSource) {
  // 처음에는 아직 아무것도 확인하지 않은 상태다. unselected(목록을 확인했지만 고른 아이 없음)와 구분해,
  // 확인이 끝나기 전에 일반 화면의 내용·요청이 시작되지 않게 한다(#626-S2, #694 리뷰)
  let state: ServerPetState = { status: "loading", pet: null, requestedId: null };
  let save: SelectionSaveState = { status: "idle" };
  let saveRun = 0;
  let recheck: AccessRecheckState = { status: "idle" };
  let recheckRun = 0;
  // 재조회를 시작한 아이. 같은 아이를 다시 확인하는 동안(홈 전환·탭 복귀)은 그 결과를 이어 쓴다
  let recheckPetId: string | null = null;
  // 마지막으로 읽거나 저장한 계정 선택의 version. 모르면 저장 전에 다시 읽는다
  let accountVersion: number | null = null;
  let entry: EntryCheckState = { key: null, pending: false };
  let entryRun = 0;
  // 진입 확인은 끝났지만 그 뒤 시작된 확인(포커스 등)이 아직 진행 중이다. 그 결과가 나오면 진입 확인을 끝낸다
  let entryWaiting = false;
  let active = true, view = 0, session = 0;
  let selected: string | null = null;
  let homeHandoff: { petId: string; session: number; generation: number; expiresAt: number } | null = null;
  const access = new Map<string, number>();
  const listeners = new Set<() => void>();
  const events = new Set<(event: Event, petId: string | null) => void>();
  const refreshWaiters = new Set<(cancelled?: boolean) => void>();
  function publish(next: ServerPetState) {
    state = next;
    if (entryWaiting && next.status !== "loading") { entryWaiting = false; entry = { key: entry.key, pending: false }; }
    listeners.forEach((fn) => fn());
    refreshWaiters.forEach((check) => check());
  }
  function cancel() {
    view++;
    refreshWaiters.forEach((check) => check(true));
  }
  function event(type: Event, petId: string | null) { events.forEach((fn) => fn(type, petId)); }
  function setSave(next: SelectionSaveState) {
    save = next;
    listeners.forEach((fn) => fn());
  }
  function setRecheck(next: AccessRecheckState) {
    recheck = next;
    listeners.forEach((fn) => fn());
  }
  function clearRecheck() {
    recheckRun++; recheckPetId = null;
    if (recheck.status !== "idle") setRecheck({ status: "idle" });
  }
  function stopSaving() {
    saveRun++;
    if (save.status !== "idle") setSave({ status: "idle" });
    clearRecheck();
  }
  function expire() {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return;
    stopSaving();
    session++; view++; selected = null; homeHandoff = null; accountVersion = null; hint.clear(accountId);
    publish({ status: "session-lost", pet: null, requestedId: null });
    event("session-lost", null); onSessionLost();
  }
  async function confirm(petId: string, explicit: boolean) {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return false;
    homeHandoff = null;
    // 다른 아이의 확인이 시작되면 이전 접근 상실의 재조회 결과는 더 쓰지 않는다.
    // 같은 아이를 다시 확인하는 동안은 진행 중이거나 끝난 재조회를 이어 쓴다
    if (petId !== recheckPetId) clearRecheck();
    const request = ++view, epoch = session, generation = access.get(petId) ?? 0;
    publish({ status: "loading", pet: null, requestedId: petId });
    try {
      const pet = await get(petId);
      if (!active || !isSessionCurrent() || epoch !== session || request !== view) return false;
      access.set(petId, (access.get(petId) ?? 0) + 1);
      // 접근이 다시 확인됐으면 접근 상실 재조회 결과는 더 쓰지 않는다
      if (recheckPetId === petId) clearRecheck();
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
  function revoke(petId: string, status: "forbidden" | "missing") {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return;
    access.set(petId, (access.get(petId) ?? 0) + 1);
    clearRecheck();
    // 지금 보고 있지 않은 아이여도 이번 세션의 선택·홈 전환·힌트에서 뺀다(#681)
    if (selected === petId) selected = null;
    if (homeHandoff?.petId === petId) homeHandoff = null;
    if (hint.read(accountId) === petId) hint.clear(accountId);
    if (state.requestedId === petId) {
      view++;
      publish({ status, pet: null, requestedId: petId });
    }
    event("pet-access-lost", petId);
  }
  // 명시적 대상 없이 들어오면 계정의 마지막 선택을 서버에서 읽는다. 없거나 접근을 잃었으면 접근 가능한 아이가 1마리일 때만 연결한다.
  // 복원과 자동 연결은 새 선택이 아니므로 저장하지 않는다(#626-S1)
  async function restore(source: AccountSelectionSource) {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return false;
    let request = ++view;
    const epoch = session;
    const stale = () => !active || !isSessionCurrent() || epoch !== session || request !== view;
    publish({ status: "loading", pet: null, requestedId: null });
    try {
      const remembered = await source.get();
      if (stale()) return false;
      accountVersion = remembered.version;
      if (remembered.petId !== null) {
        if (await confirm(remembered.petId, false)) return true;
        // 기억한 아이의 접근이 사라진 경우에만 다른 아이를 찾는다. 통신 실패는 그 아이의 재시도로 둔다
        if (!active || !isSessionCurrent() || epoch !== session || state.status !== "unselected") return false;
        request = ++view;
        publish({ status: "loading", pet: null, requestedId: null });
      }
      const pets = await source.list();
      if (stale()) return false;
      // 여러 마리면 첫 아이를 임의로 고르지 않고 관리에서 고르게 한다
      if (pets.length === 1) return confirm(pets[0].id, false);
      // 목록을 확인한 결과가 0마리일 때만 첫 선택으로 보낸다. 조회 실패는 아래 error로 남긴다(#626-S2)
      publish({ status: pets.length === 0 ? "empty" : "unselected", pet: null, requestedId: null });
      return false;
    } catch (cause) {
      if (stale()) return false;
      if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") { expire(); return false; }
      publish({ status: "error", pet: null, requestedId: null });
      return false;
    }
  }
  // 접근을 잃은 뒤 남은 아이가 있는지 다시 읽는다. 실패하면 차단한 채 다시 불러올 수 있게 한다. 늦은 결과는 다른 아이·세션에 쓰지 않는다(#626-S5)
  async function recheckAccessible(source: AccountSelectionSource) {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return;
    const run = ++recheckRun, epoch = session, revoked = state.requestedId;
    recheckPetId = revoked;
    const current = () => active && isSessionCurrent() && epoch === session && run === recheckRun && state.requestedId === revoked;
    setRecheck({ status: "checking" });
    try {
      const pets = await source.list();
      if (current()) setRecheck({ status: "done", remaining: pets.length });
    } catch (cause) {
      if (!current()) return;
      if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") { expire(); return; }
      setRecheck({ status: "failed" });
    }
  }
  // 명시적으로 고른 아이만 계정 선택으로 저장한다. 늦게 끝난 이전 저장은 새 계정·새 선택을 바꾸지 못한다(#626-S5)
  async function persist(source: AccountSelectionSource, petId: string): Promise<boolean> {
    if (!active || !isSessionCurrent() || state.status === "session-lost") return false;
    const run = ++saveRun, epoch = session;
    const current = () => active && isSessionCurrent() && epoch === session && run === saveRun;
    setSave({ status: "saving", petId });
    try {
      if (accountVersion === null) {
        const latest = await source.get();
        if (!current()) return false;
        accountVersion = latest.version;
      }
      const saved = await source.put(petId, accountVersion);
      if (!current()) return false;
      accountVersion = saved.version;
      setSave({ status: "idle" });
      return true;
    } catch (cause) {
      if (!current()) return false;
      const code = cause instanceof ApplicationError ? cause.code : null;
      if (code === "UNAUTHORIZED") { expire(); return false; }
      // 접근 회수·없는 아이는 저장 실패가 아니라 접근 상실이다. 그 아이의 화면을 정리하고 관리에서 다시 고르게 한다
      if (code === "FORBIDDEN" || code === "NOT_FOUND") {
        setSave({ status: "idle" });
        revoke(petId, code === "FORBIDDEN" ? "forbidden" : "missing");
        await recheckAccessible(source);
        return false;
      }
      // 다른 기기가 먼저 바꿨다. 최신 version만 읽고 자동으로 다시 보내지 않는다
      if (code === "CONFLICT") {
        try {
          const latest = await source.get();
          if (current()) accountVersion = latest.version;
        } catch (reload) {
          if (!current()) return false;
          // 다시 읽다가 세션이 끝났으면 저장 실패가 아니라 로그인 복구다
          if (reload instanceof ApplicationError && reload.code === "UNAUTHORIZED") { expire(); return false; }
          accountVersion = null;
        }
        if (!current()) return false;
      }
      setSave({ status: "failed", petId });
      return false;
    }
  }
  // 선택 버튼 직후의 홈 전환 한 번만 확인 결과를 이어 쓰게 표시한다
  function handOffHome(id: string) {
    if (!active || !isSessionCurrent() || state.status !== "ready" || state.pet?.id !== id) return false;
    homeHandoff = { petId: id, session, generation: access.get(id)!, expiresAt: now() + 5000 };
    return true;
  }
  // 등록·참여 완료는 선택 저장이 성공한 뒤에 홈으로 간다. 저장만 실패하면 확인한 아이를 둔 채 저장만 다시 시도하게 한다(#626-S4)
  async function finishSetup(id: string): Promise<SetupResult> {
    if (!active || !isSessionCurrent() || state.status !== "ready" || state.pet?.id !== id) return "unconfirmed";
    if (account && !await persist(account, id))
      return active && isSessionCurrent() && state.status === "ready" && state.pet?.id === id ? "unsaved" : "unconfirmed";
    return handOffHome(id) ? "saved" : "unconfirmed";
  }
  function resolve(explicitId?: string, enteringHomeFromSelection = false): Promise<boolean> {
    const handoff = homeHandoff;
    homeHandoff = null;
    // 선택 버튼 직후의 홈 전환 한 번만 이어 쓴다. 포커스·직접 링크·재진입은 재조회한다.
    if (enteringHomeFromSelection && explicitId !== undefined && handoff?.petId === explicitId &&
        active && isSessionCurrent() && handoff.session === session && handoff.generation === access.get(explicitId) &&
        now() < handoff.expiresAt && state.status === "ready" && state.pet?.id === explicitId) return Promise.resolve(true);
    // 계정 선택이 있으면 브라우저 힌트는 서버 선택을 덮지 않는다
    const id = explicitId ?? selected ?? (account ? null : hint.read(accountId));
    // 이번 세션에 고른 아이의 접근이 사라졌으면 남은 아이를 다시 찾는다. 마지막 아이였으면 0마리로 이어진다(#626-S4)
    if (id !== null && explicitId === undefined && account) {
      const epoch = session;
      return confirm(id, false).then((ok) => ok || !active || !isSessionCurrent() || epoch !== session || state.status !== "unselected" || state.requestedId !== id ? ok : restore(account));
    }
    if (id !== null) return confirm(id, explicitId !== undefined);
    if (account) return restore(account);
    view++; publish({ status: "unselected", pet: null, requestedId: null });
    return Promise.resolve(false);
  }
  function setEntry(next: EntryCheckState) {
    entry = next;
    listeners.forEach((fn) => fn());
  }
  return {
    getSnapshot: () => state,
    getSaveSnapshot: () => save,
    getRecheckSnapshot: () => recheck,
    getEntrySnapshot: () => entry,
    retryRecheck() {
      if (account && recheck.status === "failed") void recheckAccessible(account);
    },
    // 주소로 연 아이에 접근할 수 없으면 남은 아이가 있는지 확인한다. 0마리면 첫 선택으로 보낸다(#626-S3)
    checkRemaining() {
      if (account && (state.status === "forbidden" || state.status === "missing") && recheck.status === "idle") void recheckAccessible(account);
    },
    expire,
    denyAccess(petId: string) { revoke(petId, "forbidden"); },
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
      if (!confirmed || !handOffHome(id)) return false;
      if (account) void persist(account, id);
      return true;
    },
    async completeSetup(id: string): Promise<SetupResult> {
      return await confirm(id, true) ? finishSetup(id) : "unconfirmed";
    },
    retrySetupSave: finishSetup,
    retrySave() {
      if (account && save.status === "failed") void persist(account, save.petId);
    },
    // 주소가 바뀔 때마다 부른다. 그 진입의 확인이 끝날 때까지 entry.pending을 유지한다(#626-S3, #694 리뷰)
    enter(key: string, explicitId?: string, enteringHomeFromSelection = false) {
      const run = ++entryRun;
      entryWaiting = false;
      setEntry({ key, pending: true });
      return resolve(explicitId, enteringHomeFromSelection).finally(() => {
        if (run !== entryRun) return;
        if (state.status === "loading") entryWaiting = true;
        else setEntry({ key, pending: false });
      });
    },
    resolve,
    activate() { active = true; },
    cancel,
    dispose(clearHint = true) {
      stopSaving();
      active = false; session++; cancel(); selected = null; homeHandoff = null; accountVersion = null;
      if (clearHint) hint.clear(accountId);
    },
  };
}
