"use client";
import Link from "next/link";
import { useEffect, useImperativeHandle, useRef, useState, useSyncExternalStore, type Ref } from "react";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { AttachmentPhoto } from "@/components/PhotoAttachmentCarousel";
import { MediaPlayer } from "@/components/MediaAttachments";
import { RecordActionLink } from "@/components/RecordAction";
import { journalItems } from "@/features/diary/utils/journalItems";
import { formatDate } from "@/lib/date";
import { anotherMemory, gardenMemories } from "../utils/gardenMemories";
import { createGardenMemoryPicker } from "../utils/gardenMemoryPicker";
import s from "./GardenMemoryDialog.module.css";
import sheet from "./GardenSheet.module.css";

export type GardenMemoryDialogHandle = { reveal: () => void };

/** 나비가 데려온 기억 모달(#692-S9). 데모 세션은 데모 기록에서, 서버 세션은 무작위 기억 API로 고른다 */
export function GardenMemoryDialog({ petId, ref }: { petId: string; ref: Ref<GardenMemoryDialogHandle> }) {
  const app = useApp();
  return app.sessionSource === "demo"
    ? <DemoMemoryDialog petId={petId} ref={ref} />
    : <ServerMemoryDialog key={`${app.account?.id}:${petId}`} petId={petId} accountId={app.account?.id ?? null} ref={ref} />;
}

function useSheet(open: boolean) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const node = dialog.current;
    if (open && node && !node.open) node.showModal();
    if (!open && node?.open) node.close();
  }, [open]);
  return dialog;
}

function Sheet({ open, onClose, children }: { open: boolean; onClose: () => void; children: React.ReactNode }) {
  const dialog = useSheet(open);
  return <dialog ref={dialog} className={sheet.sheet} onClose={onClose} onClick={(e) => { if (e.target === e.currentTarget) onClose(); }} aria-labelledby="garden-memory-title">
    <div className={s.sheetTop}>
      <span>나비가 데려온 기억</span>
      <button className="icon-button" type="button" onClick={onClose} aria-label="기억 닫기"><Icon name="close" /></button>
    </div>
    {children}
  </dialog>;
}

function DemoMemoryDialog({ petId, ref }: { petId: string; ref: Ref<GardenMemoryDialogHandle> }) {
  const app = useApp();
  const memories = gardenMemories(app.sessionSource, petId, journalItems(app.state), app.account?.id);
  const [open, setOpen] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const previous = useRef<string | null>(null);
  function reveal() {
    const next = anotherMemory(memories, previous.current);
    previous.current = next?.key ?? null;
    setSelected(next?.key ?? null);
    setOpen(true);
  }
  useImperativeHandle(ref, () => ({ reveal }));
  const memory = memories.find((item) => item.key === selected);
  const close = () => setOpen(false);
  return <Sheet open={open} onClose={close}>
    {memory ? <>
      <span className={s.kind}>{memory.item.kind === "DIARY" ? "다이어리" : "오늘의 질문"}</span>
      <h2 id="garden-memory-title">{memory.item.kind === "QUESTION_ANSWER" ? memory.item.question : memory.item.title || "제목 없는 일기"}</h2>
      <p className={s.date}>{formatDate(memory.item.recordedDate)}{memory.item.authorName ? ` · ${memory.item.authorName}` : ""}</p>
      {memory.item.photoUrl && <div className={s.photo}><Photo src={memory.item.photoUrl} alt="그날의 기억" /></div>}
      <p className={s.body}>{memory.item.body}</p>
      {memory.item.attachments?.slice(0, 5).map((file) => <MediaPlayer key={file.id} file={file} />)}
      <Actions href={memory.href} onClose={close} onAnother={reveal} busy={false} />
    </> : <div className={s.empty}>
      <Icon name="book" size={32} />
      <h2 id="garden-memory-title">아직 나비가 품은 기억이 없어요</h2>
      <p>남겨 둔 일기와 질문의 답변이 이곳에서 반짝일 거예요.</p>
      <RecordActionLink full href={`/pets/${petId}/diary/new`}>첫 기억 남기기</RecordActionLink>
    </div>}
  </Sheet>;
}

function ServerMemoryDialog({ petId, accountId, ref }: { petId: string; accountId: string | null; ref: Ref<GardenMemoryDialogHandle> }) {
  const app = useApp();
  const [picker] = useState(() => createGardenMemoryPicker(app.dependencies.gardenMemory));
  const state = useSyncExternalStore(picker.subscribe, picker.getSnapshot, picker.getSnapshot);
  const [open, setOpen] = useState(false);
  // 아이·계정이 바뀌어 이 모달이 사라지면 진행 중인 요청과 직전 기억을 버린다
  useEffect(() => () => picker.reset(), [picker]);
  function reveal() {
    if (!accountId) return;
    setOpen(true);
    picker.reveal(accountId, petId);
  }
  useImperativeHandle(ref, () => ({ reveal }));
  function close() { setOpen(false); picker.close(); }
  // 다른 기억을 불러오는 동안은 직전 기억과 버튼을 그대로 두고, 새 기억이 오면 초점을 제목으로 옮긴다(#740 리뷰)
  const memory = state.status === "ready" || state.status === "loading" ? state.memory ?? null : null;
  const busy = state.status === "loading";
  const title = useRef<HTMLHeadingElement>(null);
  const shownId = state.status === "ready" ? `${state.memory.type}:${state.memory.id}` : null;
  const lastShown = useRef<string | null>(null);
  useEffect(() => {
    if (shownId && lastShown.current && shownId !== lastShown.current) title.current?.focus();
    if (shownId) lastShown.current = shownId;
  }, [shownId]);
  return <Sheet open={open} onClose={close}>
    {memory ? <>
      <span className={s.kind}>{memory.type === "DIARY" ? "다이어리" : memory.mode === "GARDEN" ? "회상 질문" : "오늘의 질문"}</span>
      <h2 id="garden-memory-title" ref={title} tabIndex={-1}>{memory.title || (memory.type === "DIARY" ? "제목 없는 일기" : "질문")}</h2>
      <p className={s.date}>{formatDate(memory.date)} · {memory.authorName}</p>
      {memory.thumbnailUrl && <div className={s.photo}><AttachmentPhoto src={memory.thumbnailUrl} alt="그날의 기억" className="" /></div>}
      <p className={s.body}>{memory.excerpt}</p>
      {memory.hasAudio && <p className={s.audio}><Icon name="mic" size={14} /> 음성 기록이 있어요. 원문에서 들어 보세요.</p>}
      <Actions href={`/pets/${petId}/${memory.type === "DIARY" ? "diary" : "questions/answers"}/${memory.id}`} onClose={close} onAnother={reveal} busy={busy} />
    </> : state.status === "failed" ? <div className={s.empty} role="alert">
      <Icon name="book" size={32} />
      <h2 id="garden-memory-title">기억을 불러오지 못했어요</h2>
      <p>잠시 뒤 다시 시도해 주세요.</p>
      <button type="button" className="button secondary" onClick={reveal}>다시 시도</button>
    </div> : state.status === "empty" ? <div className={s.empty}>
      <Icon name="book" size={32} />
      <h2 id="garden-memory-title">아직 나비가 품은 기억이 없어요</h2>
      <p>남겨 둔 일기와 질문의 답변이 이곳에서 반짝일 거예요.</p>
      <RecordActionLink full href={`/pets/${petId}/diary/new`}>첫 기억 남기기</RecordActionLink>
    </div> : <div className={s.empty} role="status">
      <Icon name="book" size={32} />
      <h2 id="garden-memory-title">나비가 기억을 데려오고 있어요</h2>
    </div>}
  </Sheet>;
}

// 불러오는 동안은 disabled 대신 aria-disabled로 표시해 버튼에 있던 초점을 잃지 않게 한다
function Actions({ href, onClose, onAnother, busy }: { href: string; onClose: () => void; onAnother: () => void; busy: boolean }) {
  return <div className={s.actions}>
    <Link className="button primary" href={href} onClick={onClose}>원문 보기<Icon name="arrow" size={16} /></Link>
    <button type="button" className="button secondary" aria-disabled={busy} onClick={() => { if (!busy) onAnother(); }}>{busy ? "다른 기억을 불러오는 중…" : "다른 기억"}</button>
  </div>;
}
