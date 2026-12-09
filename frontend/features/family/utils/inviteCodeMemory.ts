import type { InviteCode } from "../types/serverFamily";

// 서버는 초대 코드를 해시로만 저장해, 이미 만든 코드를 다시 알려 줄 수 없다.
// 소유주가 만든 코드를 이 브라우저에 계정·반려동물별로 기억해, 화면을 나갔다 들어와도 만료 전까지 같은 코드를 보여 준다 (#1079, 12/9 QA)
type Store = Pick<Storage, "getItem" | "setItem" | "removeItem">;

const keyOf = (accountId: string, petId: string) => `pawmento.inviteCode.${accountId}.${petId}`;

// 사생활 보호 모드처럼 저장소를 열 수 없으면 null이다. 그때는 기억하지 않는다
export function browserStore(): Store | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

export function rememberInviteCode(store: Store | null, accountId: string, petId: string, code: InviteCode) {
  try {
    store?.setItem(keyOf(accountId, petId), JSON.stringify(code));
  } catch {
    // 저장하지 못하면 기억하지 않는다. 코드는 이번 화면에서만 보인다
  }
}

// 만료됐거나 값이 깨졌으면 지우고 null을 돌려준다
export function recallInviteCode(store: Store | null, accountId: string, petId: string, now: number): InviteCode | null {
  if (!store) return null;
  const key = keyOf(accountId, petId);
  try {
    const raw = store.getItem(key);
    if (!raw) return null;
    const saved = JSON.parse(raw) as Partial<InviteCode>;
    if (typeof saved.code === "string" && typeof saved.expiresAt === "string" && Date.parse(saved.expiresAt) > now)
      return { code: saved.code, expiresAt: saved.expiresAt };
    store.removeItem(key);
  } catch {
    // 깨진 값이나 막힌 저장소는 기억이 없는 것으로 본다
  }
  return null;
}

export function forgetInviteCode(store: Store | null, accountId: string, petId: string) {
  try {
    store?.removeItem(keyOf(accountId, petId));
  } catch {
    // 지우지 못해도 만료 시각이 지나면 recallInviteCode가 쓰지 않는다
  }
}
