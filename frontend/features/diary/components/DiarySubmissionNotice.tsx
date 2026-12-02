"use client";
import { useEffect } from "react";
import Link from "next/link";
import { useDiarySubmission } from "../hooks/DiarySubmissionContext";
import { hasSubmissionContent, matchesSubmission } from "../utils/submissionCheck";
import type { DiaryReadEntry } from "../types/DiaryRead";
export function DiarySubmissionNotice({ petId, record }: { petId: string; record?: DiaryReadEntry }) {
  const { submission, remember, observe } = useDiarySubmission();
  useEffect(() => { if (record) observe([record.diaryId]); }, [observe, record]);
  if (!submission || submission.petId !== petId) return null;
  const matches = record && matchesSubmission(record, submission);
  return <section className="error" role="status">
    <p>{record ? matches ? "이 기록에 제출한 내용과 첨부가 반영돼 있어요." : hasSubmissionContent(record, submission) ? "같은 내용의 기록이지만 이번 저장 결과로 확정할 수 없어요." : "이 기록은 제출한 내용과 달라요. 저장 결과는 아직 확인되지 않았어요." : "저장 결과를 확인하고 있어요. 목록에서 남긴 기록을 골라 상세 내용을 확인해 주세요. 보이지 않아도 미저장으로 확정할 수 없어요."}</p>
    {record && !matches && <Link className="text-link" href={`/pets/${petId}/diary`}>다른 기록 확인</Link>}
    <button type="button" className="text-link" onClick={() => remember(null)}>{matches ? "확인 마치기" : "결과 확인 그만두기"}</button>
    {!matches && <small>확인 중인 파일은 자동으로 삭제하거나 다시 저장하지 않아요.</small>}
  </section>;
}
