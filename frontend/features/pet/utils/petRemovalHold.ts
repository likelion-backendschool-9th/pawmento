// 제거를 마치고 남은 목록을 확인하기 전인 관리 상세의 아이. 이 동안 탭 복귀 재조회가 선택 상태를 바꿔도
// 그 관리 상세를 내리지 않아 제거 완료 상태와 '목록 다시 확인'이 남는다 (#708-S7, #814 재리뷰).
// 관리 상세가 닫히면(목록 확인 뒤 이동 포함) 푼다
let heldPetId: string | null = null;
const listeners = new Set<() => void>();

function set(next: string | null) {
  if (heldPetId === next) return;
  heldPetId = next;
  listeners.forEach((fn) => fn());
}

export const petRemovalHold = {
  hold: (petId: string) => set(petId),
  release: (petId: string) => { if (heldPetId === petId) set(null); },
  get: () => heldPetId,
  subscribe(fn: () => void) {
    listeners.add(fn);
    return () => { listeners.delete(fn); };
  },
};
