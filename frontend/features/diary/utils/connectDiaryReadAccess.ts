import type { createDiaryReadScope, DiaryReadContext } from "../hooks/diaryReadScope.ts";
import type { createServerPetSelection } from "../../pet/utils/serverPetSelection.ts";

/** 공통 접근 결과와 다이어리 요청 세대를 연결한다. 업무 데이터를 보관하지 않는다. */
export function connectDiaryReadAccess(scope: ReturnType<typeof createDiaryReadScope>,
  pet: Pick<ReturnType<typeof createServerPetSelection>, "subscribeAccess" | "expire" | "denyAccess">,
  context: () => DiaryReadContext, isSessionCurrent: () => boolean) {
  const unwatchPet = pet.subscribeAccess((event) => {
    if (!isSessionCurrent()) return;
    if (event === "pet-confirmed") scope.confirmPetAccess(context());
    else scope.setContext(context());
  });
  const unwatchScope = scope.subscribe((reason) => {
    if (!isSessionCurrent()) return;
    if (reason === "session-lost") pet.expire();
    if (reason === "pet-access-lost") {
      const petId = context().petId;
      if (petId) pet.denyAccess(petId);
    }
  });
  return () => { unwatchPet(); unwatchScope(); };
}
