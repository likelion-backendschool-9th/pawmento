"use client";
import Link from "next/link";
import type { DiaryWriteFailure } from "../api/diaryWriteApi";
const messages: Record<DiaryWriteFailure, string> = {
  unauthorized: "로그인이 필요해요.", forbidden: "이 기록을 변경할 권한이 없어요. 접근 권한을 다시 확인해 주세요.",
  "location-consent": "위치를 붙여 저장하려면 위치정보 동의가 필요해요. 작성 중인 내용은 유지했어요. 동의하거나 위치를 빼고 저장해 주세요.",
  "location-proof": "일기 위치 저장 확인이 만료됐어요. 다시 저장하거나 위치를 빼고 저장해 주세요.",
  "location-share-conflict": "가족 목록이나 위치가 바뀌었거나 공유 확인이 만료됐어요. 위치와 공유할 가족을 다시 확인해 주세요.",
  missing: "기록을 찾을 수 없어요.", conflict: "기록·첨부·사진 위치 사용 상태가 달라졌어요. 작성 중인 내용은 유지했어요. 최신 상태를 확인해 주세요.",
  invalid: "제목·내용·날짜와 첨부 파일을 확인해 주세요.", unknown: "저장 결과를 확인하지 못했어요. 목록을 확인한 뒤 다시 시도해 주세요.",
  failed: "처리 결과를 확인하지 못했어요. 기록을 다시 확인해 주세요.",
};
export function DiaryWriteError({ failure, petId, latest, confirmAccess, inspect, reviewFiles, reviewEdit, reviewing }: { failure: DiaryWriteFailure | null; petId: string; latest?: () => void; confirmAccess: () => void; inspect?: () => void; reviewFiles?: () => void; reviewEdit?: () => void; reviewing?: boolean }) {
  if (!failure) return null;
  return <div className="error" role="alert">
    <p>{messages[failure]}</p>
    {failure === "forbidden" && <button type="button" className="button secondary" onClick={confirmAccess}>접근 다시 확인</button>}
    {failure === "conflict" && !latest && reviewFiles && <button type="button" className="button secondary" onClick={reviewFiles}>첨부 다시 확인</button>}
    {failure === "conflict" && reviewEdit && <button type="button" className="button secondary" disabled={reviewing} onClick={reviewEdit}>{reviewing ? "기록 버전 확인 중…" : "버전 확인 후 첨부 다듬기"}</button>}
    {failure === "conflict" && latest && <button type="button" className="button secondary" onClick={latest}>최신 기록 확인</button>}
    {failure === "unknown" && inspect ? <button type="button" className="text-link" onClick={inspect}>저장 결과 확인</button> : <Link className="text-link" href={`/pets/${petId}/diary`}>목록 확인</Link>}
  </div>;
}
