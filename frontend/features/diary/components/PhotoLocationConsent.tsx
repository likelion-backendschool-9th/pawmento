"use client";
import Link from "next/link";
import { useEffect, useId, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useDiaryConsent } from "../hooks/DiaryConsentContext";
import type { DiaryReadAttachment, DiaryReadEntry } from "../types/DiaryRead";
import { ServerDiaryAttachment } from "./ServerDiaryAttachment";
import styles from "./ServerDiary.module.css";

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

export function PhotoLocationConsent({ record, disabled }: { record: DiaryReadEntry; disabled: boolean }) {
  const { account } = useApp();
  const consent = useDiaryConsent();
  const [photo, setPhoto] = useState<DiaryReadAttachment | null>(null);
  const opener = useRef<HTMLButtonElement | null>(null);
  if (record.createdBy !== account?.id) return null;
  const photos = record.attachments.filter(file => file.type === "IMAGE");
  if (!photos.length) return null;
  const pending = consent.request && ["pending", "unknown", "refreshing"].includes(consent.request.status);
  return <section className={styles.consent} aria-label="사진 위치 사용 관리">
    <h2>사진 위치 사용 관리</h2>
    <p>사진을 올린 가족만 위치 사용을 철회할 수 있어요.</p>
    {pending && consent.request?.diaryId !== record.diaryId && <p>다른 기록의 위치 사용 결과를 먼저 확인해 주세요. <Link href={`/pets/${consent.request!.petId}/diary/${consent.request!.diaryId}`}>결과 확인하기</Link></p>}
    <ul>{photos.map((file, index) => <li key={file.assetId}><span>사진 {index + 1}</span><button type="button" className="text-link" disabled={disabled || !!pending} onClick={event => { opener.current = event.currentTarget; setPhoto(file); }}>위치 사용 철회</button></li>)}</ul>
    {photo && !disabled && !pending && <ConsentDialog file={photo} photoIndex={photos.findIndex(file => file.assetId === photo.assetId) + 1} opener={opener} close={() => setPhoto(null)} confirm={() => {
      const assetId = photo.assetId; setPhoto(null); void consent.revoke(record.petId, record.diaryId, assetId);
    }} />}
  </section>;
}
function ConsentDialog({ file, photoIndex, opener, close, confirm }: { file: DiaryReadAttachment; photoIndex: number; opener: React.RefObject<HTMLButtonElement | null>; close: () => void; confirm: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null), title = useId(), description = useId();
  useEffect(() => {
    const element = dialog.current, overflow = document.body.style.overflow;
    element?.showModal(); document.body.style.overflow = "hidden";
    return () => {
      element?.close(); document.body.style.overflow = overflow;
      // DOM 교체 후에도 실제 열기 버튼을 복원하기 위해 종료 시점의 ref를 읽는다.
      // eslint-disable-next-line react-hooks/exhaustive-deps
      const target = opener.current;
      if (target?.isConnected && target.getClientRects().length) target.focus();
    };
  }, [opener]);
  return <dialog ref={dialog} className={styles.confirm} aria-labelledby={title} aria-describedby={description} onCancel={event => { event.preventDefault(); close(); }}>
    <h2 id={title}>사진 {photoIndex}의 위치 사용을 철회할까요?</h2>
    <ServerDiaryAttachment file={file} index={photoIndex - 1} />
    <div id={description}><p>이 사진을 사용하는 다른 자동 위치 기록도 바뀔 수 있어요. 사진과 이야기는 남아 있어요.</p><p>다시 위치를 쓰려면 원본 사진을 새로 추가해 주세요. 위치정보에 동의한 경우 촬영 위치를 다시 써요.</p></div>
    <div className={styles.actions}><button type="button" className="button secondary" onClick={close}>닫기</button><button type="button" className="button" onClick={confirm}>위치 사용 철회하기</button></div>
  </dialog>;
}
