// 산책 준비 화면에서 내 위치를 미리 볼 때, 위치 권한 상태에 따라 할 일을 정한다.
// - request: 위치를 요청한다. 처음 열 때 아직 묻지 않은 상태(prompt)나 권한 조회를 못 하는 브라우저도
//   요청해서 권한 창을 띄운다. iPhone Safari는 기본이 '묻기'라 요청하지 않으면 위치가 끝내 안 잡힌다.
// - unavailable·permission: 대기 중인 요청을 무효화하고 상태만 보여 준다. 권한이 철회된 뒤 늦게 도착한
//   성공 응답이 위치를 다시 띄우지 않게 하기 위해서다.
export type PreviewPermissionAction = "request" | "unavailable" | "permission";

export function previewPermissionAction(state: PermissionState | undefined, initial: boolean): PreviewPermissionAction {
  if (state === "granted") return "request";
  if (state === "denied") return "unavailable";
  return initial ? "request" : "permission";
}
