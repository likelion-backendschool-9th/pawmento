"use client";

import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { consentBlocksEdit, useDiaryConsent } from "../hooks/DiaryConsentContext";
import { useDiaryMutation } from "../hooks/useDiaryMutation";
import { useDiarySubmission } from "../hooks/DiarySubmissionContext";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { DiaryWriteError } from "./DiaryWriteError";
import { PhotoLocationConsent } from "./PhotoLocationConsent";
import styles from "./ServerDiary.module.css";

export function DiaryLocationPrivacy({ record, latest }: { record: DiaryReadEntry; latest: () => void }) {
  const { account, dependencies: { diaryWrite } } = useApp();
  const selection = useSelectedPetContext();
  const consent = useDiaryConsent();
  const { submission } = useDiarySubmission();
  const mutation = useDiaryMutation(record.petId, "edit");
  const [open, setOpen] = useState(false);
  const [policy, setPolicy] = useState<"legacy" | "account" | "failed" | null>(null);
  const [notice, setNotice] = useState("");
  const author = account?.id === record.createdBy;
  const hasPoint = !!record.location && record.location.latitude !== null;
  const hasPhotos = record.attachments.some(file => file.type === "IMAGE");
  const blocked = mutation.busy || submission?.petId === record.petId ||
    consentBlocksEdit(consent.request, record.petId, record.diaryId, record.attachments.map(file => file.assetId));

  useEffect(() => {
    if (!author || !hasPoint || (hasPhotos && !open)) return;
    let current = true;
    void diaryWrite.locationWritePolicy().then(
      accountBased => { if (current) setPolicy(accountBased ? "account" : "legacy"); },
      () => { if (current) setPolicy("failed"); },
    );
    return () => { current = false; };
  }, [open, author, hasPoint, hasPhotos, diaryWrite]);

  const canManageShare = hasPoint && policy === "legacy";
  const policyUnavailable = hasPoint && policy === "failed";
  if (!author || (!hasPhotos && !canManageShare && !policyUnavailable)) return null;

  function stopSharing() {
    if (blocked || policy !== "legacy") return;
    setNotice("");
    void mutation.run(
      async () => {
        if (await diaryWrite.locationWritePolicy()) return false;
        await diaryWrite.revokeLegacyLocationShare(record.petId, record.diaryId, record.version);
        return true;
      },
      revoked => {
        if (revoked) { setNotice("이 일기의 가족 위치 공유를 해제했어요."); latest(); }
        else setPolicy("account");
      },
    );
  }

  return (
    <details className={styles.privacy} onToggle={event => {
      setOpen(event.currentTarget.open);
      if (hasPhotos && !event.currentTarget.open) setPolicy(null);
    }}>
      <summary>위치 관리</summary>
      {hasPhotos && <PhotoLocationConsent record={record} disabled={blocked} />}
      {canManageShare && (
        <button type="button" className="text-link" disabled={blocked} onClick={stopSharing}>가족 위치 공유 해제</button>
      )}
      {policyUnavailable && <p role="status">공유 설정을 읽지 못했어요. 위치 관리를 닫고 다시 열어 주세요.</p>}
      {notice && <p role="status">{notice}</p>}
      <DiaryWriteError failure={mutation.failure} petId={record.petId} latest={latest}
        confirmAccess={() => void selection.confirm(record.petId)} />
    </details>
  );
}
