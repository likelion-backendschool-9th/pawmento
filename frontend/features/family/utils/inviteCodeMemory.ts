import type { InviteCode } from "../types/serverFamily";

// 서버는 초대 코드를 해시로만 저장해, 이미 만든 코드를 다시 알려 줄 수 없다.
// 소유주가 만든 코드를 이 브라우저에 계정·반려동물별로 기억해, 화면을 나갔다 들어와도 만료 전까지 같은 코드를 보여 준다 (#1079, 12/9 QA)
// 브라우저 저장소는 화면이 꺼내 넘겨준다. utils는 브라우저 전역을 쓰지 않는다 (#52-S9 경계 규칙)
export type InviteCodeStore = Pick<Storage, "getItem" | "setItem" | "removeItem">;

const keyOf = (accountId: string, petId: string) => `pawmento.inviteCode.${accountId}.${petId}`;

export function rememberInviteCode(store: InviteCodeStore | null, accountId: string, petId: string, code: InviteCode) {
  try {
    store?.setItem(keyOf(accountId, petId), JSON.stringify(code));
  } catch {
    // 저장하지 못하면 기억하지 않는다. 코드는 이번 화면에서만 보인다
  }
}

// 값이 깨졌으면 지우고 null을 돌려준다. 만료는 여기서 보지 않는다 (#1084 리뷰).
// expiresAt은 서버 시각이라 기기 시계와 비교하면, 시계가 빠른 기기에서 서버에 남은 코드를 먼저 지운다.
// 남았는지는 createInviteCodeRestore가 서버의 남은 시간으로 정한다
export function recallInviteCode(store: InviteCodeStore | null, accountId: string, petId: string): InviteCode | null {
  if (!store) return null;
  const key = keyOf(accountId, petId);
  try {
    const raw = store.getItem(key);
    if (!raw) return null;
    const saved = JSON.parse(raw) as Partial<InviteCode>;
    if (typeof saved.code === "string" && typeof saved.expiresAt === "string")
      return { code: saved.code, expiresAt: saved.expiresAt };
    store.removeItem(key);
  } catch {
    // 깨진 값이나 막힌 저장소는 기억이 없는 것으로 본다
  }
  return null;
}

// onlyCode를 주면 기억한 코드가 그 코드일 때만 지운다. 늦게 온 확인 결과가 그사이 새로 기억한 코드를 지우지 않게 한다 (#1084 리뷰)
export function forgetInviteCode(store: InviteCodeStore | null, accountId: string, petId: string, onlyCode?: string) {
  try {
    const key = keyOf(accountId, petId);
    if (onlyCode !== undefined) {
      const raw = store?.getItem(key);
      if (!raw || (JSON.parse(raw) as Partial<InviteCode>).code !== onlyCode) return;
    }
    store?.removeItem(key);
  } catch {
    // 지우지 못해도 다음에 들어올 때 서버가 남은 시간 0을 주면 보여 주지 않는다
  }
}

export type RestoredInviteCode = { code: string; remainingMs: number };

// 기억한 코드를 서버에 확인하는 동안 새 코드를 만들거나 가족을 내보낼 수 있다 (#1084 리뷰).
// 그때 시작된 확인의 결과는 늦게 와도 버린다. 서버가 이미 지운 코드를 다시 보여 주거나, 새로 기억한 코드를 지우지 않는다
export function createInviteCodeRestore() {
  let generation = 0;
  return {
    // 새 발급·내보내기를 시작할 때 부른다. 진행 중인 확인 결과를 버린다
    invalidate() {
      generation += 1;
    },
    // 남아 있으면 코드와 남은 시간을, 없거나 지워졌거나 그사이 무효가 됐으면 null을 돌려준다
    async restore(
      store: InviteCodeStore | null,
      accountId: string,
      petId: string,
      check: (code: string) => Promise<number>,
    ): Promise<RestoredInviteCode | null> {
      const remembered = recallInviteCode(store, accountId, petId);
      if (!remembered) return null;
      const started = generation;
      const remainingMs = await check(remembered.code);
      if (started !== generation) return null;
      if (remainingMs > 0) return { code: remembered.code, remainingMs };
      // 만료됐거나 다른 기기에서 새 코드를 만들어 지워진 코드다
      forgetInviteCode(store, accountId, petId, remembered.code);
      return null;
    },
  };
}
