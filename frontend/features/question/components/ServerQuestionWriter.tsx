"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { ArchiveNavigation } from "@/components/ArchiveNavigation";
import { RecordActionLink } from "@/components/RecordAction";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import type { ServerPet } from "../../pet/types/ServerPet";
import { useDiaryReadScope } from "../../diary/hooks/DiaryReadContext";
import { classifyDiaryReadFailure } from "../../diary/api/diaryReadApi";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { questionActions, writeMessage, type questionWriteRoute } from "../utils/questionWriteView";
import { renderQuestion } from "../utils/renderQuestion";
import { useQuestionMutation } from "../hooks/useQuestionMutation";
import type { PromptSummary, ServerAnswer } from "../types/QuestionRead";
import { QuestionHeading } from "./QuestionHeading";
import { useDiaryAttachments } from "../../diary/hooks/useDiaryAttachments";
import { useDiaryRecording } from "../../diary/hooks/useDiaryRecording";
import { ServerDiaryAttachments } from "../../diary/components/ServerDiaryAttachments";
import styles from "./TodayQuestion.module.css";
import { memoryMapArchiveLink } from "@/features/map/utils/memoryMapTabs";

type Route = NonNullable<ReturnType<typeof questionWriteRoute>>;
type Loaded = { prompt: PromptSummary | null; answer?: ServerAnswer };
export function ServerQuestionWriter({ route }: { route: Route }) {
  const selection = useSelectedPetContext(), search = useSearchParams();
  const { state, getSnapshot, subscribe } = selection;
  const [confirmed, setConfirmed] = useState(() => state.status === "ready" && state.pet?.id === route.petId ? state.pet : null);
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status === "ready" && next.pet?.id === route.petId) setConfirmed(next.pet);
    else if (["forbidden", "missing", "session-lost"].includes(next.status) || (next.requestedId && next.requestedId !== route.petId)) setConfirmed(null);
  }), [subscribe, getSnapshot, route.petId]);
  const ready = state.status === "ready" && state.pet?.id === route.petId;
  const pet = ready ? state.pet : confirmed;
  const promptId = route.kind === "new" ? search.get("promptId") ?? "" : "";
  if (!pet) return <ServerPetStatus />;
  if (route.kind === "new" && !/^[1-9]\d*$/.test(promptId)) return <p role="alert">답변을 남길 질문을 확인해 주세요. <Link href={`/pets/${pet.id}/questions/history`}>이전 질문</Link></p>;
  return <>{!ready && <ServerPetStatus />}<div hidden={!ready}>
    <QuestionForm key={`${pet.id}:${pet.mode}:${route.kind}:${route.answerId ?? promptId}`} pet={pet} ready={ready} route={route} promptId={promptId} />
  </div></>;
}
function QuestionForm({ pet, ready, route, promptId }: { pet: ServerPet; ready: boolean; route: Route; promptId: string }) {
  const app = useApp(), selection = useSelectedPetContext(), scope = useDiaryReadScope(), router = useRouter();
  const [loaded, setLoaded] = useState<Loaded | null>(null), [loadError, setLoadError] = useState("");
  const [attempt, setAttempt] = useState(0), [body, setBody] = useState("");
  const [saved, setSaved] = useState<ServerAnswer | null>(null), [reviewing, setReviewing] = useState(false);
  const [reviewMessage, setReviewMessage] = useState(""), [reviewHasAnswer, setReviewHasAnswer] = useState(false);
  const [retryAvailable, setRetryAvailable] = useState(false);
  const dirty = useRef(false), alive = useRef(false), refreshController = useRef<AbortController | null>(null);
  const filePickerOpen = useRef(false);
  const setFilePickerOpen = useCallback((open: boolean) => { filePickerOpen.current = open; }, []);
  const uploads = useDiaryAttachments(pet.id, "QUESTION_ANSWER_ATTACHMENT"), voice = useDiaryRecording(pet.id);
  const initializeAttachments = uploads.initialize;
  const submittedIds = useRef<string[]>([]);
  const attachmentBusy = uploads.blocked || voice.recording || voice.requesting || !!voice.clip;
  const mutation = useQuestionMutation(pet.id, pet.mode);
  const { subscribeAccess } = selection;
  const hasDraft = !saved && (body !== (loaded?.answer?.content ?? "") || uploads.changed || voice.recording || voice.requesting || !!voice.clip || mutation.busy || mutation.failure === "unknown");
  useUnsavedChanges(hasDraft);
  // 입력 이벤트 직후의 임시 보호는 유지하되, 변경을 되돌리면 복귀 재조회를 허용한다.
  useLayoutEffect(() => { dirty.current = hasDraft; });
  useLayoutEffect(() => { alive.current = true; return () => { alive.current = false; refreshController.current?.abort(); scope.cancel("question-result-review"); }; }, [scope]);
  useLayoutEffect(() => subscribeAccess((event, id) => {
    setRetryAvailable(false);
    // Window focus can be restored before the open file picker delivers its selection.
    if (event === "pet-confirmed" && id === pet.id && route.kind === "current" && !dirty.current && !filePickerOpen.current) {
      setLoaded(null);
      setAttempt(n => n + 1);
    }
  }), [subscribeAccess, pet.id, route.kind]);
  const answerId = route.answerId;
  useEffect(() => {
    if (!ready || loaded) return;
    const ticket = scope.begin("question-form-load"); if (!ticket || ticket.petId !== pet.id) return;
    let active = true;
    const controller = new AbortController();
    const read = app.dependencies.questionRead;
    async function load(): Promise<Loaded> {
      if (route.kind === "edit") {
        const answer = await read.answer(pet.id, answerId!, controller.signal);
        const detail = await read.prompt(pet.id, answer.promptId, 0, controller.signal);
        return { prompt: detail.prompt, answer };
      }
      let id = promptId;
      if (route.kind === "current") {
        const current = await read.current(pet.id, pet.mode, controller.signal);
        if (!current.prompt) return { prompt: null };
        id = current.prompt.promptId;
      }
      return { prompt: (await read.prompt(pet.id, id, 0, controller.signal)).prompt };
    }
    void load().then(value => {
      if (!active || !scope.isCurrent(ticket)) return;
      setLoaded(value); setLoadError(""); setBody(value.answer?.content ?? ""); initializeAttachments(value.answer?.attachments ?? []);
    }).catch(cause => {
      if (scope.reject(ticket, classifyDiaryReadFailure(cause)) && active) setLoadError("질문이나 답변을 불러오지 못했어요.");
    });
    return () => { active = false; controller.abort(); scope.cancel("question-form-load"); };
  }, [ready, loaded, scope, app.dependencies.questionRead, pet.id, pet.mode, route.kind, answerId, promptId, attempt, initializeAttachments]);
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (!ready || !loaded?.prompt || saved || mutation.busy || attachmentBusy || reviewing || ["unknown", "conflict", "forbidden", "missing"].includes(mutation.failure ?? "") || !body.trim()) return;
    setRetryAvailable(false);
    const prompt = loaded.prompt, original = loaded.answer;
    if (original && body === original.content && !uploads.changed) return;
    if (prompt.mode !== pet.mode || (original ? !questionActions(app.account!.id, pet, original).edit : !prompt.canAnswer || prompt.myAnswerId !== null)) return;
    const write = app.dependencies.questionWrite;
    const ids = [...uploads.ids], attachmentIds = original && !uploads.changed ? undefined : ids;
    await mutation.run(async () => {
      submittedIds.current = ids; uploads.markSubmitted();
      const answer = original ? await write.edit(pet.id, original.answerId, original.version, body === original.content ? undefined : body, attachmentIds)
        : (await write.create(pet.id, prompt.promptId, body, attachmentIds)).answer;
      if (answer.author.memberId !== app.account!.id || answer.promptId !== prompt.promptId || answer.mode !== pet.mode || (attachmentIds !== undefined && JSON.stringify(answer.attachments.map(file => file.assetId)) !== JSON.stringify(attachmentIds))) throw new ApplicationError("INVALID_RESPONSE", "저장 결과를 확인하지 못했어요.");
      return answer;
    }, answer => {
      setSaved(answer); dirty.current = false;
      const familyAnswers = `/pets/${pet.id}/questions/prompts/${answer.promptId}`;
      if (original) { router.replace(familyAnswers); return; }
      // 답변 저장은 이미 성공했다. 다음 질문 조회 실패를 답변 저장 실패로 바꾸지 않는다.
      const controller = new AbortController(); refreshController.current = controller;
      void app.dependencies.questionRead.current(pet.id, pet.mode, controller.signal).catch(cause => {
        if (classifyDiaryReadFailure(cause) === "session-lost") selection.expire();
      }).finally(() => {
        const current = selection.getSnapshot();
        if (alive.current && app.isHttpSessionCurrent(app.account!.id, app.sessionGeneration) && current.status === "ready" && current.pet?.id === pet.id && current.pet.mode === pet.mode)
          router.replace(familyAnswers);
      });
    }, () => uploads.releaseSubmitted(ids));
  }
  async function review() {
    if (!loaded?.prompt || reviewing) return;
    setReviewing(true); setRetryAvailable(false); setReviewMessage(""); setReviewHasAnswer(false);
    try {
      if (!await selection.confirm(pet.id)) { setReviewMessage("접근 권한을 다시 확인해 주세요."); return; }
      const ticket = scope.begin("question-result-review"); if (!ticket) return;
      try {
        if (loaded.answer) {
          const answer = await app.dependencies.questionRead.answer(pet.id, loaded.answer.answerId);
          if (!scope.isCurrent(ticket) || !alive.current) return;
          setReviewHasAnswer(true); setReviewMessage("현재 저장된 답변을 확인할 수 있어요. 작성 중인 내용은 그대로 유지했어요.");
          const currentPet = selection.getSnapshot().pet;
          if (mutation.failure !== "unknown" && currentPet && answer.version === loaded.answer.version && questionActions(app.account!.id, currentPet, answer).edit) mutation.clearAfterReview();
        } else {
          const detail = await app.dependencies.questionRead.prompt(pet.id, loaded.prompt.promptId);
          if (!scope.isCurrent(ticket) || !alive.current) return;
          setReviewHasAnswer(detail.prompt.myAnswerId !== null);
          const canResume = detail.prompt.myAnswerId === null && detail.prompt.canAnswer && detail.prompt.mode === pet.mode;
          setRetryAvailable(mutation.failure === "unknown" && canResume);
          setReviewMessage(detail.prompt.myAnswerId ? "이 질문에 등록된 내 답변이 있어요. 저장된 내용을 확인해 주세요." : canResume ? "현재 이 질문에 등록된 내 답변이 없어요. 초안을 계속 작성한 뒤 직접 다시 제출할 수 있어요. 자동으로 보내지는 않아요." : "질문 상태가 달라졌어요. 초안은 유지했어요. 가족의 답변을 확인해 주세요.");
          if (mutation.failure !== "unknown" && canResume) mutation.clearAfterReview();
        }
      } catch (cause) {
        if (scope.reject(ticket, classifyDiaryReadFailure(cause)) && alive.current) setReviewMessage("저장된 답변을 확인하지 못했어요. 작성 중인 내용은 유지했어요.");
      }
    } finally { if (alive.current) setReviewing(false); }
  }
  const history = `/pets/${pet.id}/questions/history${pet.mode === "GARDEN" && loaded?.prompt ? `?mode=${loaded.prompt.mode}` : ""}`;
  return <div className={styles.page}>
    <QuestionHeading label="DAILY QUESTION" title={route.kind === "current" ? "오늘의 질문" : route.kind === "edit" ? "답변 다듬기" : "질문에 답변 남기기"}>
      <RecordActionLink icon="book" href={history}>이전 질문</RecordActionLink>
    </QuestionHeading>
    <ArchiveNavigation petId={pet.id} active="questions" mapLink={memoryMapArchiveLink(pet.id, pet.mode)} variant="underline" />
    {!loaded ? <div className={styles.status} role={loadError ? "alert" : "status"}>{loadError || "질문을 불러오고 있어요…"}{loadError && <button type="button" className="button secondary" onClick={() => setAttempt(n => n + 1)}>다시 불러오기</button>}</div>
      : !loaded.prompt ? <div role="status"><p>아직 준비된 질문이 없어요.</p><button type="button" className="button secondary" onClick={() => { setLoaded(null); setAttempt(n => n + 1); }}>다시 확인</button></div>
      : loaded.prompt.mode !== pet.mode ? <p role="status">이전 모드의 질문은 함께 읽을 수 있어요. <Link href={`/pets/${pet.id}/questions/prompts/${loaded.prompt.promptId}`}>가족의 답변 보기</Link></p>
      : loaded.answer && !questionActions(app.account!.id, pet, loaded.answer).edit ? <p role="alert">직접 남긴 답변만 다듬을 수 있어요. <Link href={`/pets/${pet.id}/questions/prompts/${loaded.prompt.promptId}`}>가족의 답변 보기</Link></p>
      : !loaded.answer && (!loaded.prompt.canAnswer || loaded.prompt.myAnswerId) ? <p role="status">이미 내 답변을 남긴 질문이에요. <Link href={`/pets/${pet.id}/questions/prompts/${loaded.prompt.promptId}`}>가족의 답변 보기</Link></p>
      : <form className={styles.card} onSubmit={submit}>
        <div className={styles.question}>
          <span className={styles.number}>#{loaded.prompt.sequence}</span>
          <h2>{renderQuestion(pet.name, loaded.prompt.question)}</h2>
          {loaded.answer && <p>처음 남긴 날 {loaded.answer.answeredDate}은 그대로 간직해요.</p>}
        </div>
        <div className={styles.compose}>
          <div className={styles.answerLabel}>
            <label htmlFor="server-question-content">나의 답변</label>
            <span className={styles.count}>{body.length.toLocaleString()} / 3,000</span>
          </div>
          <textarea id="server-question-content" required maxLength={3000} rows={5} value={body} disabled={!ready || mutation.busy || reviewing || !!saved} readOnly={mutation.failure === "unknown"} onChange={event => { setBody(event.target.value); dirty.current = uploads.changed || event.target.value !== (loaded.answer?.content ?? ""); if (mutation.failure === "invalid") mutation.clearAfterReview(); }} placeholder="문득 떠오르는 작은 순간부터 들려주세요." />
          <div className={styles.media}>
            <ServerDiaryAttachments
              uploads={uploads} voice={voice} showLocationNotice={false} compactPreviews
              onDraftChange={() => { dirty.current = true; }}
              onFilePickerChange={setFilePickerOpen}
              disabled={!ready || mutation.busy || reviewing || !!saved || ["unknown", "conflict", "forbidden", "missing"].includes(mutation.failure ?? "")}
              acceptSelection={!mutation.busy && !reviewing && !saved && !["unknown", "conflict", "forbidden", "missing"].includes(mutation.failure ?? "")}
            />
          </div>
          {mutation.failure && <div role="alert"><p>{writeMessage(mutation.failure)}</p><button type="button" className="button secondary" disabled={!ready || reviewing} onClick={() => void review()}>{reviewing ? "저장된 답변 확인 중…" : "저장된 답변 확인"}</button></div>}
          {reviewMessage && <p role="status">{reviewMessage}</p>}
          {retryAvailable && mutation.failure === "unknown" && <button type="button" className="button secondary" disabled={!ready || reviewing || mutation.busy} onClick={() => {
            if (mutation.resumeAfterAbsentAnswer()) { uploads.releaseSubmitted(submittedIds.current); setRetryAvailable(false); setReviewMessage("초안을 이어서 작성할 수 있어요. 내용을 확인한 뒤 답변 남기기를 눌러 주세요."); }
          }}>초안 계속 작성하기</button>}
          {reviewHasAnswer && <Link className="text-link" href={`/pets/${pet.id}/questions/prompts/${loaded.prompt.promptId}`}>가족의 답변 보기</Link>}
          {saved ? <p role="status">답변을 저장했어요. <Link href={`/pets/${pet.id}/questions/prompts/${saved.promptId}`}>가족의 답변 보기</Link></p> : <button type="submit" className={`button primary full ${styles.save}`} disabled={!ready || mutation.busy || reviewing || attachmentBusy || !body.trim() || (!!loaded.answer && body === loaded.answer.content && !uploads.changed) || ["unknown", "conflict", "forbidden", "missing"].includes(mutation.failure ?? "")}>{mutation.busy ? "저장하는 중…" : loaded.answer ? "답변 저장하기" : "답변 남기기"}</button>}
        </div>
      </form>}
  </div>;
}
