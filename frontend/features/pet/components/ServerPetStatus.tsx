"use client";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { EmptyState } from "../../shell/components/WorkspaceUi";

export function ServerPetStatus() {
  const selection = useSelectedPetContext();
  const { status, requestedId } = selection.state;
  if (status === "loading") return <p className="loading-bar" role="status">아이의 공간을 확인하고 있어요…</p>;
  if (status === "error") return <div className="error" role="alert">
    반려동물 정보를 불러오지 못했어요.
    <button type="button" className="text-link" onClick={() => void (requestedId ? selection.confirm(requestedId) : selection.resolve())}>다시 시도</button>
  </div>;
  return <EmptyState title={status === "forbidden" ? "이 아이의 공간에 접근할 수 없어요" : status === "missing" ? "반려동물을 찾을 수 없어요" : "함께할 친구를 선택해 주세요"}
    body="반려동물 관리에서 함께 기록할 친구를 확인할 수 있어요." href="/pets" action="반려동물 관리" />;
}
