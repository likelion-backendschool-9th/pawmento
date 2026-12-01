"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useLayoutEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { today } from "@/lib/date";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import { PageHeading } from "../../shell/components/WorkspaceUi";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import { useConfirmNavigation } from "@/components/UnsavedChangesProvider";
import { useDiaryMutation } from "../hooks/useDiaryMutation";
import { useDiaryReadScope } from "../hooks/DiaryReadContext";
import { classifyDiaryReadFailure } from "../api/diaryReadApi";
import { diaryActions, diaryDraftError, diaryTitleLength, type DiaryDraft } from "../utils/diaryWriteView";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { MemoryDateField } from "./MemoryDateField";
import { DiaryWriteError } from "./DiaryWriteError";
import styles from "../../shell/components/Workspace.module.css";
import editorStyles from "./JournalEditor.module.css";

/** 로딩 분기보다 위에서 유지된다. 같은 아이 재확인 때도 입력·기대 버전을 보존한다. */
export function ServerDiaryWriter({ petId, diaryId }: { petId: string; diaryId?: string }) {
  const app = useApp();
  const selection = useSelectedPetContext();
  const { state } = selection;
  const router = useRouter(), search = useSearchParams();
  const confirmNavigation = useConfirmNavigation();
  const scope = useDiaryReadScope();
  const initialDate = search.get("date") ?? today();
  const [draft, setDraft] = useState<DiaryDraft>(() => ({ title: "", content: "", recordedDate: initialDate }));
  const [baseline, setBaseline] = useState(draft);
  const [record, setRecord] = useState<DiaryReadEntry | null>(null);
  const [loadError, setLoadError] = useState("");
  const [retry, setRetry] = useState(0);
  const [validation, setValidation] = useState("");
  const [saved, setSaved] = useState(false);
  const mutation = useDiaryMutation(petId, !diaryId);
  const ready = state.status === "ready" && state.pet?.id === petId;
  const dirty = !saved && JSON.stringify(draft) !== JSON.stringify(baseline);
  useUnsavedChanges(dirty);
  // 접근 상실에는 숨김만 하지 않고 메모리의 초안/상세를 즉시 폐기한다.
  const { subscribe, getSnapshot } = selection;
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (!["forbidden", "missing", "session-lost"].includes(next.status) && (next.requestedId === null || next.requestedId === petId)) return;
    const empty = { title: "", content: "", recordedDate: today() };
    setDraft(empty); setBaseline(empty); setRecord(null);
    setLoadError(""); setValidation(""); setSaved(false);
  }), [subscribe, getSnapshot, petId]);
  useEffect(() => {
    if (!ready || !diaryId || record) return;
    let active = true;
    const ticket = scope.begin("diary-edit-load");
    if (!ticket) return;
    void app.dependencies.diaryRead.get(petId, diaryId).then((entry) => {
      if (!active || !scope.isCurrent(ticket)) return;
      const input = { title: entry.title ?? "", content: entry.content, recordedDate: entry.recordedDate };
      setRecord(entry); setDraft(input); setBaseline(input); setLoadError("");
    }).catch((cause) => {
      const accepted = scope.reject(ticket, classifyDiaryReadFailure(cause));
      if (active && accepted) setLoadError(cause instanceof Error ? cause.message : "기록을 불러오지 못했어요.");
    });
    return () => { active = false; scope.cancel("diary-edit-load"); };
  }, [app.dependencies.diaryRead, diaryId, petId, ready, record, retry, scope]);
  // 한 번 폐기한 초안은 재접근 성공 시 새 작성/최신 편집 데이터로 시작한다.
  if (!ready) return <><ServerPetStatus />{state.status === "forbidden" && <button type="button" className="button secondary" onClick={() => void selection.confirm(petId)}>접근 다시 확인</button>}</>;
  if (diaryId && !record) return <div role={loadError ? "alert" : "status"}>{loadError || "기록을 불러오고 있어요…"}{loadError && <button className="button secondary" onClick={() => setRetry(v => v + 1)}>다시 시도</button>}<Link href={`/pets/${petId}/diary`}>다이어리</Link></div>;
  if (record && !diaryActions(app.account!.id, state.pet!.accessRole === "OWNER", record).edit) return <div role="alert">직접 남긴 기록만 다듬을 수 있어요.<Link href={`/pets/${petId}/diary/${diaryId}`}>기록 보기</Link></div>;
  function change(field: keyof DiaryDraft, value: string) { setSaved(false); setDraft(old => ({ ...old, [field]: value })); setValidation(""); }
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const error = diaryDraftError(draft, today(), !!record?.attachments.length);
    if (error) { setValidation(error); return; }
    await mutation.run(() => diaryId && record ? app.dependencies.diaryWrite.edit(petId, diaryId, record.version, draft) : app.dependencies.diaryWrite.create(petId, draft), (entry) => {
      setSaved(true); setBaseline(draft);
      router.replace(`/pets/${petId}/diary/${entry.diaryId}`);
    });
  }
  function latest() {
    if (confirmNavigation()) { setSaved(true); router.replace(`/pets/${petId}/diary/${diaryId}`); }
  }
  return <>
    <Link className="text-link" href={`/pets/${petId}/diary${diaryId ? `/${diaryId}` : ""}`}>← {diaryId ? "기록으로 돌아가기" : "다이어리"}</Link>
    <PageHeading title={diaryId ? "우리의 이야기 다듬기" : "다이어리 쓰기"} body="완벽한 문장보다 지금의 마음이면 충분해요." />
    <form onSubmit={submit} className={`${styles.editor} ${styles.diaryEditor} ${editorStyles.form}`}>
      <section className={styles.editorFields}>
        <fieldset disabled={mutation.busy} className={editorStyles.serverFields}>
          <div className={editorStyles.titleField}><label htmlFor="server-diary-title"><span>제목 <span className={editorStyles.required}>(필수)</span></span>
            <input id="server-diary-title" required aria-invalid={diaryTitleLength(draft.title) > 100} value={draft.title} onChange={e => change("title", e.target.value)} placeholder="오늘의 기억에 이름을 붙여 주세요" aria-describedby="server-title-count" />
          </label><small id="server-title-count">{diaryTitleLength(draft.title)} / 100자</small></div>
          <MemoryDateField value={draft.recordedDate} mode={state.pet!.mode} onChange={date => change("recordedDate", date)} />
          <label htmlFor="server-diary-content">우리의 이야기</label>
          <textarea id="server-diary-content" value={draft.content} onChange={e => change("content", e.target.value)} rows={8} placeholder="기억하고 싶은 순간을 남겨 주세요" />
          <small>{draft.content.length} / 3,000자</small>
        </fieldset>
        {record && record.attachments.length > 0 && <p>기존 사진·목소리 {record.attachments.length}개는 그대로 간직해요.</p>}
        {validation && <p className="error" role="alert">{validation}</p>}
        <DiaryWriteError failure={mutation.failure} petId={petId} latest={diaryId ? latest : undefined} confirmAccess={() => void selection.confirm(petId)} />
        <button className="button" disabled={mutation.busy || mutation.failure === "forbidden" || mutation.failure === "missing" || mutation.failure === "conflict"} type="submit">{mutation.busy ? "저장하는 중…" : "기록 저장하기"}</button>
      </section>
    </form>
  </>;
}
