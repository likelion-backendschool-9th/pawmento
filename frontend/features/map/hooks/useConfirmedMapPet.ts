"use client";

import { useLayoutEffect, useState } from "react";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";

export function useConfirmedMapPet(petId: string) {
  const { state, shownPet, getSnapshot, subscribe, subscribeAccess } = useSelectedPetContext();
  const ready = state.status === "ready" && state.pet?.id === petId;
  // 산책 기록·추억 핀 칸을 오가면 화면을 새로 그린다. 같은 아이를 다시 확인하는 동안 마지막 확인 결과로 그려 번쩍이지 않게 한다(#1007-S25)
  const [confirmed, setConfirmed] = useState(() => ready ? state.pet : shownPet?.id === petId ? shownPet : null);
  useLayoutEffect(() => {
    const update = () => {
      const next = getSnapshot();
      if (next.status === "ready" && next.pet?.id === petId) setConfirmed(next.pet);
      else if (next.status === "forbidden" || next.status === "missing" ||
        next.status === "session-lost" || (next.requestedId && next.requestedId !== petId)) setConfirmed(null);
    };
    const stop = subscribe(update);
    const stopAccess = subscribeAccess((event, id) => {
      if (event === "session-lost" || (event === "pet-access-lost" && id === petId)) setConfirmed(null);
    });
    update();
    return () => { stop(); stopAccess(); };
  }, [getSnapshot, subscribe, subscribeAccess, petId]);

  const pet = ready ? state.pet : confirmed;
  // 같은 아이를 다시 확인하는 중이면 "확인하고 있어요" 줄을 띄우지 않는다. 화면은 확인이 끝날 때까지 누를 수 없다(inert)
  return { pet, ready, rechecking: !ready && !!pet && state.status === "loading" && state.requestedId === petId };
}
