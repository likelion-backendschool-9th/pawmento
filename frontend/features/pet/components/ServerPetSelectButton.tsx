"use client";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { Icon } from "@/components/Icon";

export function ServerPetSelectButton({ petId }: { petId: string }) {
  const selection = useSelectedPetContext();
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState(false);
  return <>
    <button type="button" className="button secondary full" disabled={pending} onClick={async () => {
      setPending(true); setFailed(false);
      const confirmed = await selection.confirmForHome(petId);
      if (confirmed) router.push(`/home?petId=${petId}`);
      else { setFailed(true); setPending(false); }
    }}>{pending ? "확인 중…" : "이 친구와 기록하기"}<Icon name="arrow" size={17} /></button>
    {failed && <p className="error" role="alert">선택을 확인하지 못했어요. 다시 시도해 주세요.</p>}
  </>;
}
