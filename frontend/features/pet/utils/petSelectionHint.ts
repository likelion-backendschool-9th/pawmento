type StorageLike = Pick<Storage, "getItem" | "setItem" | "removeItem">;
// UI 선택 힌트만 보관한다. 접근 권한·프로필·기록을 저장하지 않는다.
export function createPetSelectionHint(storage: () => StorageLike) {
  const key = (accountId: string) => `pawmento:selected-server-pet:${accountId}`;
  return {
    read(accountId: string): string | null {
      try {
        const value = JSON.parse(storage().getItem(key(accountId)) ?? "null");
        return value?.source === "http" && value.accountId === accountId && typeof value.petId === "string" && /^[1-9]\d*$/.test(value.petId) ? value.petId : null;
      } catch { return null; }
    },
    write(accountId: string, petId: string) {
      try { storage().setItem(key(accountId), JSON.stringify({ source: "http", accountId, petId })); } catch { /* 힌트 저장 실패는 진입을 막지 않는다. */ }
    },
    clear(accountId: string) {
      try { storage().removeItem(key(accountId)); } catch { /* 선택 힌트는 선택 사항이다. */ }
    },
  };
}
