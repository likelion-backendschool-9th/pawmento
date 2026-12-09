"use client";
import Image from "next/image";
import { FILE_BYTES } from "../../media/utils/photoInput";
import { useEffect, useId, useRef, useState } from "react";
import { RecordActionButton } from "@/components/RecordAction";
import { PhotoAttachmentCarousel, type PhotoSlide } from "@/components/PhotoAttachmentCarousel";
import { VoiceAttachmentPreview } from "@/components/VoiceAttachmentPreview";
import type { useDiaryAttachments, AttachmentInput } from "../hooks/useDiaryAttachments";
import type { useDiaryRecording } from "../hooks/useDiaryRecording";
import styles from "./ServerDiaryAttachments.module.css";
type Uploads = ReturnType<typeof useDiaryAttachments>;
const stageText = { preparing: "사진을 안전하게 준비하는 중…", queued: "전송 대기", uploading: "업로드 중…", checking: "파일 검증 중…", ready: "첨부 준비 완료", failed: "파일을 다시 선택해 주세요", unknown: "결과 확인 필요", waiting: "전송 상태 확인 완료" };
export function ServerDiaryAttachments({
  uploads, voice, disabled, acceptSelection, showLocationNotice = true, compactPreviews = false,
  onDraftChange, onFilePickerChange,
}: {
  uploads: Uploads;
  voice: ReturnType<typeof useDiaryRecording>;
  disabled: boolean;
  acceptSelection: boolean;
  showLocationNotice?: boolean;
  compactPreviews?: boolean;
  onDraftChange?: () => void;
  onFilePickerChange?: (open: boolean) => void;
}) {
  const [photoError, setPhotoError] = useState("");
  const photo = useRef<HTMLInputElement>(null), audio = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (!onFilePickerChange) return;
    const inputs = [photo.current, audio.current];
    const cancel = () => onFilePickerChange(false);
    inputs.forEach(input => input?.addEventListener("cancel", cancel));
    return () => inputs.forEach(input => input?.removeEventListener("cancel", cancel));
  }, [onFilePickerChange]);
  const clipAudio = useRef<HTMLAudioElement>(null);
  useEffect(() => { if (disabled) clipAudio.current?.pause(); }, [disabled]);
  useEffect(() => {
    const stopHidden = () => { if (document.hidden) clipAudio.current?.pause(); };
    document.addEventListener("visibilitychange", stopHidden);
    return () => document.removeEventListener("visibilitychange", stopHidden);
  }, []);
  const [voiceOpen, setVoiceOpen] = useState(false);
  const voicePanelId = useId();
  const photos: PhotoSlide[] = compactPreviews ? uploads.items.filter(item => item.type === "IMAGE" && !item.removed).map(item => {
    const needsCheck = item.asset && item.stage === "unknown";
    const canRetry = item.stage === "waiting";
    return {
      id: item.key, src: previewSource(item) ?? "", label: "",
      remove: () => { onDraftChange?.(); uploads.remove(item.key); },
      status: item.stage === "failed" || item.stage === "unknown" || canRetry
        ? item.message ?? stageText[item.stage]
        : item.existing && !item.existing.available ? "사진을 불러올 수 없어요." : undefined,
      retry: needsCheck ? () => uploads.check(item) : canRetry ? () => uploads.retry(item) : undefined,
      retryLabel: needsCheck ? "상태 확인" : "다시 전송",
    };
  }) : [];
  const otherItems = compactPreviews ? uploads.items.filter(item => item.type !== "IMAGE" || item.removed) : uploads.items;
  const clip = voice.clip;
  const clipPlayer = clip && <audio ref={clipAudio} key={clip.url} controls preload="none" src={clip.url} aria-label="녹음 미리듣기" />;
  function openFilePicker(input: HTMLInputElement | null) {
    if (!input) return;
    onFilePickerChange?.(true);
    input.click();
  }
  function closeFilePicker() {
    onFilePickerChange?.(false);
  }
  function attachRecording() {
    if (!clip) return;
    void uploads.add([clip.file], "AUDIO").then(() => {
      voice.discard();
      if (compactPreviews) setVoiceOpen(false);
    });
  }
  return <section className={styles.root} aria-label="사진과 목소리 첨부">
    <div className={styles.buttons}>
      <RecordActionButton icon="image" disabled={disabled || voice.recording || voice.requesting} onClick={() => openFilePicker(photo.current)}>사진 추가</RecordActionButton>
      <RecordActionButton icon="mic" aria-expanded={voiceOpen} aria-controls={voiceOpen ? voicePanelId : undefined}
        disabled={disabled || voice.recording || voice.requesting} onClick={() => setVoiceOpen(v => !v)}>목소리 추가</RecordActionButton>
    </div>
    <input ref={photo} aria-label="사진 파일 선택" hidden type="file" multiple accept="image/jpeg,image/png,image/webp" onChange={e => { if (acceptSelection) {
      const files = Array.from(e.target.files ?? []); if (files.length) onDraftChange?.(); setPhotoError("");
      if (files.length + uploads.count > 5) setPhotoError("사진과 목소리를 합쳐 5개까지 추가할 수 있어요.");
      else if (files.some(file => !file.size || file.size > FILE_BYTES)) setPhotoError("파일당 최대 15MB까지 추가할 수 있어요.");
      else void uploads.add(files, "IMAGE");
    } e.target.value = ""; closeFilePicker(); }} />
    <input ref={audio} aria-label="음성 파일 선택" hidden type="file" accept="audio/webm,audio/ogg,audio/mp4,audio/mpeg,.m4a"
      onChange={e => {
        const files = Array.from(e.target.files ?? []);
        if (acceptSelection && files.length) {
          onDraftChange?.();
          void uploads.add(files, "AUDIO");
          if (compactPreviews) setVoiceOpen(false);
        }
        e.target.value = "";
        closeFilePicker();
      }} />
    <p className={styles.notice}>{showLocationNotice && "사진의 촬영 위치는 위치정보에 동의한 경우에만 써요. "}사진·목소리 합쳐 5개, 파일당 최대 15MB까지 추가할 수 있어요.</p>
    {photoError && <p className="error" role="alert">{photoError}</p>}
    {voiceOpen && <div id={voicePanelId} className={compactPreviews ? styles.voiceComposer : styles.voice}>
      {(!compactPreviews || !clip || voice.recording) && <div className={compactPreviews ? styles.voiceMethods : undefined}>
        <div className={compactPreviews ? styles.voiceOptions : styles.buttons}>
          <RecordActionButton icon={voice.recording ? "stop" : "mic"} danger={compactPreviews && voice.recording}
            disabled={disabled || voice.requesting || (!voice.recording && uploads.count >= 5)}
            onClick={() => { onDraftChange?.(); if (voice.recording) voice.stop(); else void voice.start(); }}>
            {voice.recording ? "녹음 마치기" : voice.requesting ? "마이크 확인 중…" : "녹음 시작"}
          </RecordActionButton>
          {compactPreviews ? (
            <RecordActionButton icon="plus" disabled={disabled || voice.recording || voice.requesting || uploads.count >= 5}
              onClick={() => openFilePicker(audio.current)}>음성 파일 선택</RecordActionButton>
          ) : (
            <button type="button" className="text-link" disabled={disabled || voice.recording || voice.requesting}
              onClick={() => openFilePicker(audio.current)}>음성 파일 선택</button>
          )}
        </div>
        {voice.recording && <p className={styles.recordingTime} role="status">{Math.floor(voice.duration / 60)}:{String(voice.duration % 60).padStart(2, "0")} / 5:00</p>}
      </div>}
      {voice.error && <p className="error" role="alert">{voice.error}</p>}
      {clip && (compactPreviews ? (
        <VoiceAttachmentPreview disabled={disabled} onRemove={voice.discard} removeLabel="미리 듣는 녹음 삭제"
          action={<RecordActionButton icon="check" disabled={disabled || uploads.count >= 5}
            onClick={attachRecording}>이 목소리 첨부</RecordActionButton>}>
          {clipPlayer}
        </VoiceAttachmentPreview>
      ) : <>
        {clipPlayer}
        <div className={styles.buttons}>
          <button type="button" className="button secondary" disabled={disabled || uploads.count >= 5} onClick={attachRecording}>이 목소리 첨부</button>
          <button type="button" className="text-link" disabled={disabled} onClick={voice.discard}>녹음 지우기</button>
        </div>
      </>)}
    </div>}
    {uploads.notice && <p role="status" className={styles.notice}>{uploads.notice}</p>}
    {photos.length > 0 && <PhotoAttachmentCarousel photos={photos} disabled={disabled} onReorder={(from, to) => {
      onDraftChange?.();
      uploads.movePhoto(from, to);
    }} />}
    {otherItems.length > 0 && <ul className={compactPreviews ? styles.voiceList : styles.list} aria-label={compactPreviews ? "목소리와 제외한 첨부" : "첨부 파일 슬라이드"}>
      {otherItems.map(item => {
        const remove = () => { onDraftChange?.(); uploads.remove(item.key); };
        const restore = () => { onDraftChange?.(); uploads.restore(item.key); };
        const unavailable = item.existing && !item.existing.available;
        const status = item.message ?? (unavailable ? "기존 첨부를 이용할 수 없어요. 저장할 때는 유지해요." : stageText[item.stage]);
        const canCheck = item.asset && ["checking", "unknown"].includes(item.stage);
        const canRetry = item.stage === "waiting";
        const recovery = <>
          {canCheck && <button type="button" className="text-link" disabled={disabled} onClick={() => uploads.check(item)}>상태 확인</button>}
          {canRetry && <button type="button" className="text-link" disabled={disabled} onClick={() => uploads.retry(item)}>다시 전송</button>}
        </>;
        if (item.removed) return <li key={item.key} className={compactPreviews ? styles.excluded : styles.item}>
          <p>기존 첨부를 제외했어요.</p>
          <button type="button" className="text-link" disabled={disabled} onClick={restore}>제거 취소</button>
        </li>;
        if (compactPreviews) return <li key={item.key}>
          <VoiceAttachmentPreview disabled={disabled} onRemove={remove}>
            <Preview item={item} disabled={disabled} />
            {(item.stage !== "ready" || unavailable) && <p className={styles.stage} role="status">
              {item.stage === "preparing" ? "목소리를 준비하는 중…" : status}
            </p>}
            {(canCheck || canRetry) && <div className={styles.buttons}>{recovery}</div>}
          </VoiceAttachmentPreview>
        </li>;
        return <li key={item.key} className={styles.item}>
          <Preview item={item} disabled={disabled} />
          <span className={styles.name}>{item.name}</span>
          <p className={styles.stage} role="status">{status}</p>
          <div className={styles.buttons}>
            <button type="button" className="text-link" disabled={disabled} onClick={remove}>제거</button>
            {recovery}
          </div>
        </li>;
      })}
    </ul>}
  </section>;
}
function previewSource(item: AttachmentInput) {
  if (item.existing) return item.existing.available ? item.existing.thumbnailUrl ?? item.existing.contentUrl : undefined;
  return item.localUrl ?? item.asset?.previewPath ?? undefined;
}

function Preview({ item, disabled }: { item: AttachmentInput; disabled: boolean }) {
  const src = item.existing ? (item.existing.available ? item.existing.contentUrl : null) : item.stage === "ready" ? item.asset?.previewPath : item.localUrl;
  const [failed, setFailed] = useState(false), [attempt, setAttempt] = useState(0);
  const audio = useRef<HTMLAudioElement>(null);
  useEffect(() => {
    const element = audio.current;
    return () => { if (element) { element.pause(); element.removeAttribute("src"); element.load(); } };
  }, [src, failed]);
  useEffect(() => { if (disabled) audio.current?.pause(); }, [disabled]);
  useEffect(() => {
    const stopHidden = () => { if (document.hidden) audio.current?.pause(); };
    document.addEventListener("visibilitychange", stopHidden);
    return () => document.removeEventListener("visibilitychange", stopHidden);
  }, []);
  // 로컬 재생도 사용자가 누른 경우에만 시작한다. URL 변경/제거 시 브라우저가 재생을 종료한다.
  if (!src) return null;
  if (failed) return <button type="button" className="text-link" onClick={() => { setFailed(false); setAttempt(v => v + 1); }}>미리보기를 다시 확인</button>;
  return item.type === "IMAGE" ? <div className={styles.image}><Image key={`${src}:${attempt}`} src={src} fill unoptimized alt="첨부 사진 미리보기" onError={() => setFailed(true)} /></div> : <audio ref={audio} key={`${src}:${attempt}`} controls preload="none" src={src} aria-label="첨부 목소리" onError={() => setFailed(true)} />;
}
