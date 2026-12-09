// 제거를 마치고 남은 목록을 확인 중인 아이. 소유 카드 제거와 가족 탈퇴가 겹쳐도
// 각 흐름의 목록 확인이나 화면 이탈이 끝날 때까지 관리 화면을 열어 둔다 (#708-S7, #133-S11).
const heldPetIds = new Set<string>();
const listeners = new Set<() => void>();

function publish() {
  listeners.forEach((fn) => fn());
}

export const petRemovalHold = {
  hold(petId: string) {
    if (heldPetIds.has(petId)) return;
    heldPetIds.add(petId);
    publish();
  },
  release(petId: string) {
    if (heldPetIds.delete(petId)) publish();
  },
  get: () => heldPetIds.values().next().value ?? null,
  subscribe(fn: () => void) {
    listeners.add(fn);
    return () => { listeners.delete(fn); };
  },
};
