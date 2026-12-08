import type { ServerPet, ServerPetState } from "../types/ServerPet.ts";

// 화면 틀(모드 색·메뉴)에 보일 아이(#1007-S25).
// 주소를 옮길 때마다 같은 아이를 다시 확인하는데, 그동안 아이가 없는 것으로 그리면 일반 모드 색이 번쩍인다.
// 같은 아이를 다시 확인하는 중이면 마지막으로 확인한 그 아이를 그대로 보인다. 다른 아이이거나 접근을 잃으면 보이지 않는다.
export function shownPet(state: ServerPetState, lastConfirmed: ServerPet | null): ServerPet | null {
  if (state.status === "ready") return state.pet;
  if (state.status === "loading" && lastConfirmed && lastConfirmed.id === state.requestedId) return lastConfirmed;
  return null;
}
