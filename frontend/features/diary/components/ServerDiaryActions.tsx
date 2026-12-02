"use client";
import { useEffect, useId, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { RecordActionButton, RecordActionLink } from "@/components/RecordAction";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { consentBlocksEdit, useDiaryConsent } from "../hooks/DiaryConsentContext";
import { PhotoLocationConsent } from "./PhotoLocationConsent";
import { useDiarySubmission } from "../hooks/DiarySubmissionContext";
import { useDiaryMutation } from "../hooks/useDiaryMutation";
import { diaryActions } from "../utils/diaryWriteView";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { DiaryWriteError } from "./DiaryWriteError";
import styles from "./ServerDiary.module.css";

export function ServerDiaryActions({ record, latest }: { record: DiaryReadEntry; latest: () => void }) {
  const app = useApp(), router = useRouter();
  const selection = useSelectedPetContext();
  const { submission } = useDiarySubmission();
  const consent = useDiaryConsent();
  const consentBlocked = consentBlocksEdit(consent.request, record.petId, record.diaryId, record.attachments.map(file => file.assetId));
  const confirming = submission?.petId === record.petId;
  const permissions = diaryActions(app.account!.id, selection.state.pet?.accessRole === "OWNER", record);
  const [open, setOpen] = useState(false);
  const mutation = useDiaryMutation(record.petId, "delete");
  const blocked = consentBlocked || confirming || mutation.busy || mutation.failure === "conflict" || mutation.failure === "forbidden" || mutation.failure === "missing";
  return <><PhotoLocationConsent record={record} disabled={blocked} /><section className={styles.actions} aria-label="기록 관리">
    {permissions.edit && !consentBlocked && !confirming && !mutation.busy && <RecordActionLink href={`/pets/${record.petId}/diary/${record.diaryId}/edit`}>이야기 다듬기</RecordActionLink>}
    {permissions.delete && <RecordActionButton icon="trash" danger disabled={blocked} onClick={() => setOpen(true)}>기록 삭제</RecordActionButton>}
    <DiaryWriteError failure={mutation.failure} petId={record.petId} latest={latest} confirmAccess={() => void selection.confirm(record.petId)} />
    {open && <DeleteDialog record={record} busy={mutation.busy} close={() => { if (!mutation.busy) setOpen(false); }} confirm={() => {
      void mutation.run(() => app.dependencies.diaryWrite.delete(record.petId, record.diaryId, record.version), () => router.replace(`/pets/${record.petId}/diary`)).finally(() => setOpen(false));
    }} />}
  </section></>;
}
function DeleteDialog({ record, busy, close, confirm }: { record: DiaryReadEntry; busy: boolean; close: () => void; confirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null), title = useId(), description = useId();
  useEffect(() => {
    const el = dialog.current, focused = document.activeElement, overflow = document.body.style.overflow;
    el?.showModal(); document.body.style.overflow = "hidden";
    return () => { el?.close(); document.body.style.overflow = overflow; if (focused instanceof HTMLElement) focused.focus(); };
  }, []);
  return <dialog ref={dialog} className={styles.confirm} aria-labelledby={title} aria-describedby={description} onCancel={event => { event.preventDefault(); close(); }}>
    <h2 id={title}>이 기록을 지울까요?</h2>
    <p>{record.title || "제목 없는 일기"}</p>
    <p id={description}>{record.author.displayName || "작성자 미상"}님이 남긴 기록이에요. 삭제하면 함께 보는 가족에게도 사라져요.</p>
    <div className={styles.actions}>
      <button className="button secondary" type="button" disabled={busy} onClick={close}>간직할게요</button>
      <button className="button" type="button" disabled={busy} onClick={confirm}>{busy ? "지우는 중…" : "삭제하기"}</button>
    </div>
  </dialog>;
}
