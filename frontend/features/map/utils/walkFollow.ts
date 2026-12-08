// 산책 지도가 내 위치를 따라가는지 정한다(#1007-S3).
// 사용자가 지도를 끌거나 확대·축소하면 멈추고, "내 위치" 버튼을 누르면 다시 따라간다.
// 코드가 지도를 옮긴 것(따라가기, 버튼)은 사용자가 움직인 것으로 보지 않는다.
export type WalkFollowEvent = "userMove" | "locate" | "codeMove";

export const INITIAL_FOLLOWING = true;

export function followAfter(following: boolean, event: WalkFollowEvent): boolean {
  if (event === "userMove") return false;
  if (event === "locate") return true;
  return following;
}
