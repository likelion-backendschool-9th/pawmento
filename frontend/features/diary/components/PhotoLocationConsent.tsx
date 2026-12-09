"use client";
import { useDiaryConsent } from "../hooks/DiaryConsentContext";

export function DiaryConsentStatus({ petId, diaryId, refreshFailed, retry }: { petId: string; diaryId: string; refreshFailed: boolean; retry: () => void }) {
  const { offlineNotice } = useDiaryConsent();
  return <>
    {offlineNotice?.petId === petId && offlineNotice.diaryId === diaryId && <p role="status">인터넷에 연결한 뒤 다시 시도해 주세요. 아직 요청을 보내지 않았어요.</p>}
    <ConsentRequestStatus petId={petId} diaryId={diaryId} refreshFailed={refreshFailed} retry={retry} />
  </>;
}
function ConsentRequestStatus({ petId, diaryId, refreshFailed, retry }: { petId: string; diaryId: string; refreshFailed: boolean; retry: () => void }) {
  const consent = useDiaryConsent();
  const request = consent.request;
  if (!request || request.petId !== petId || request.diaryId !== diaryId) return null;
  if (request.status === "pending") return <p role="status">사진 위치 사용 철회를 확인하고 있어요…</p>;
  if (request.status === "unknown") return <div className="error" role="status">
    <p>사진 위치 사용 철회 결과를 확인하지 못했어요. 확인할 때까지 이 기록을 다듬을 수 없어요.</p>
    <p>같은 사진의 철회 요청을 다시 보내 결과를 확인해 주세요.</p>
    {request.failure && request.failure !== "unknown" && <p>{failureMessage(request.failure)}</p>}
    <button type="button" className="button secondary" onClick={() => void consent.revoke(petId, diaryId, request.assetId)}>철회 결과 다시 확인</button>
  </div>;
  if (request.status === "refreshing") return <div role="status"><p>{refreshFailed ? "위치 사용은 철회됐지만 변경된 기록을 불러오지 못했어요." : "위치 사용을 철회했어요. 변경된 기록을 불러오고 있어요…"}</p>{refreshFailed && <button type="button" className="button secondary" onClick={retry}>변경된 기록 다시 보기</button>}</div>;
  if (request.status === "unavailable") return <p role="status">사진 위치 사용은 철회됐어요. 이 기록은 더 이상 확인할 수 없어요.</p>;
  if (request.status === "done") return <p role="status">이 사진의 위치 사용을 철회했어요. 사진과 이야기는 그대로 남아 있어요.</p>;
  return <div className="error" role="alert"><p>{failureMessage(request.failure)}</p><button type="button" className="text-link" onClick={retry}>기록 다시 확인</button></div>;
}

function failureMessage(failure: string | undefined) {
  return failure === "forbidden" ? "이 사진의 위치 사용을 철회할 권한이 없어요. 사진을 올린 가족만 변경할 수 있어요."
    : failure === "missing" ? "철회할 사진을 찾을 수 없어요. 기록을 다시 확인해 주세요."
    : failure === "conflict" ? "사진 상태가 달라졌어요. 기록을 다시 확인한 뒤 시도해 주세요."
    : "위치 사용을 변경하지 못했어요. 기록을 다시 확인해 주세요.";
}
