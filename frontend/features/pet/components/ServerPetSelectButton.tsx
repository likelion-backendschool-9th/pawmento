"use client";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import type { SetupResult } from "../utils/serverPetSelection";
import { Icon } from "@/components/Icon";

/** setup: 등록·참여 완료 화면의 버튼. 선택 저장이 성공한 뒤에 홈으로 가고, 저장만 실패하면 저장만 다시 시도한다(#626-S4) */
export function ServerPetSelectButton({ petId, setup = false, indicateCurrent = false }: { petId: string; setup?: boolean; indicateCurrent?: boolean }) {
  const selection = useSelectedPetContext();
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState<Exclude<SetupResult, "saved"> | null>(null);
  const current = indicateCurrent && selection.state.status === "ready" && selection.state.pet?.id === petId;
  const saveOnly = setup && failed === "unsaved";
  return <>
    <button type="button" className="button secondary full" disabled={pending || current} aria-pressed={indicateCurrent ? current : undefined} onClick={async () => {
      setPending(true); setFailed(null);
      const result: SetupResult = !setup ? (await selection.confirmForHome(petId) ? "saved" : "unconfirmed")
        : saveOnly ? await selection.retrySetupSave(petId) : await selection.completeSetup(petId);
      if (result === "saved") router.push(`/home?petId=${petId}`);
      else { setFailed(result); setPending(false); }
    }}>{current ? "현재 기록 중인 아이" : pending ? "확인 중…" : saveOnly ? "다시 저장하기" : "이 아이와 기록하기"}<Icon name="arrow" size={17} /></button>
    {failed === "unconfirmed" && <p className="error" role="alert">선택을 확인하지 못했어요. 다시 시도해 주세요.</p>}
    {failed === "unsaved" && <p className="error" role="alert">다음에 이어볼 아이로 저장하지 못했어요. 다시 저장해 주세요.</p>}
  </>;
}
