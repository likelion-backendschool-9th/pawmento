"use client";
import { useEffect } from "react";
import { redirect, RedirectType } from "next/navigation";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { EmptyState } from "../../shell/components/WorkspaceUi";

export function ServerPetStatus() {
  const selection = useSelectedPetContext();
  const { status, requestedId } = selection.state;
  const recheck = selection.recheckState;
  const { checkRemaining } = selection;
  // 주소로 연 아이에 접근할 수 없으면 남은 아이를 확인해 0마리인지 가린다(#626-S3)
  useEffect(() => { if (status === "forbidden" || status === "missing") checkRemaining(); }, [status, requestedId, checkRemaining]);
  if (status === "empty") redirect("/welcome", RedirectType.replace);
  if (status === "loading") return <p className="visually-hidden" role="status">아이의 공간을 확인하고 있어요…</p>;
  // 선택 저장이 접근 상실로 거절된 뒤에는 남은 아이를 다시 확인한 결과로 다음 길을 정한다(#626-S5)
  if ((status === "forbidden" || status === "missing") && recheck.status === "checking")
    return <p className="visually-hidden" role="status">함께할 수 있는 친구를 다시 확인하고 있어요…</p>;
  if ((status === "forbidden" || status === "missing") && recheck.status === "failed") return <div className="error" role="alert">
    이 아이의 공간에 더 이상 들어갈 수 없어요. 함께할 수 있는 친구를 확인하지 못했어요.
    <button type="button" className="text-link" onClick={selection.retryRecheck}>다시 불러오기</button>
  </div>;
  if ((status === "forbidden" || status === "missing") && recheck.status === "done" && recheck.remaining === 0) redirect("/welcome", RedirectType.replace);
  if (status === "error") return <div className="error" role="alert">
    반려동물 정보를 불러오지 못했어요.
    <button type="button" className="text-link" onClick={() => void (requestedId ? selection.confirm(requestedId) : selection.resolve())}>다시 시도</button>
  </div>;
  return <EmptyState title={status === "forbidden" ? "이 아이의 공간에 접근할 수 없어요" : status === "missing" ? "반려동물을 찾을 수 없어요" : "함께할 친구를 선택해 주세요"}
    body="반려동물 관리에서 함께 기록할 친구를 확인할 수 있어요." href="/pets" action="반려동물 관리" />;
}
