"use client";
import { useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { classifyDiaryReadFailure } from "../api/diaryReadApi";
import { canRetryAttachmentConflict } from "../utils/diaryWriteView";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { useDiaryReadScope } from "./DiaryReadContext";

export function useDiaryConflictReview(record: DiaryReadEntry | null, onUnchanged: () => void) {
  const app = useApp(), scope = useDiaryReadScope();
  const pending = useRef(false);
  const [busy, setBusy] = useState(false), [message, setMessage] = useState("");
  useLayoutEffect(() => () => { scope.cancel("diary-conflict-check"); }, [scope]);
  async function review() {
    if (!record || pending.current) return;
    const ticket = scope.begin("diary-conflict-check"); if (!ticket) return;
    pending.current = true; setBusy(true); setMessage("");
    try {
      const latest = await app.dependencies.diaryRead.get(record.petId, record.diaryId);
      if (!scope.isCurrent(ticket)) return;
      if (canRetryAttachmentConflict(record, latest, app.account!.id)) {
        onUnchanged(); setMessage("일기 버전은 그대로예요. 첨부를 확인한 뒤 다시 저장할 수 있어요.");
      } else setMessage("기록이 변경됐어요. 초안은 유지했어요. 최신 기록을 확인한 뒤 다시 작성해 주세요.");
    } catch (cause) {
      if (scope.reject(ticket, classifyDiaryReadFailure(cause))) setMessage("기록 버전을 확인하지 못했어요. 접근 권한을 확인한 뒤 다시 시도해 주세요.");
    } finally { pending.current = false; setBusy(false); }
  }
  return { busy, message, review };
}
