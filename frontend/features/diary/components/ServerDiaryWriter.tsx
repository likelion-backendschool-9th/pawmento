"use client";
import Link from "next/link";
import { Icon } from "@/components/Icon";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { today } from "@/lib/date";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { ServerPetStatus } from "../../pet/components/ServerPetStatus";
import { PageHeading } from "../../shell/components/WorkspaceUi";
import { useUnsavedChanges } from "../../shell/hooks/useUnsavedChanges";
import { useConfirmNavigation } from "@/components/UnsavedChangesProvider";
import { useDiaryConflictReview } from "../hooks/useDiaryConflictReview";
import { consentBlocksEdit, useDiaryConsent } from "../hooks/DiaryConsentContext";
import { useDiaryMutation } from "../hooks/useDiaryMutation";
import { useDiaryReadScope } from "../hooks/DiaryReadContext";
import { diaryWriteFailure, type DiarySharePreview } from "../api/diaryWriteApi";
import { classifyDiaryReadFailure } from "../api/diaryReadApi";
import { diaryActions, diaryDraftError, diaryTitleLength, type DiaryDraft } from "../utils/diaryWriteView";
import type { DiaryReadEntry } from "../types/DiaryRead";
import { useDiaryAutoLocation } from "../hooks/useDiaryAutoLocation";
import { useDiaryAttachments } from "../hooks/useDiaryAttachments";
import { useDiaryRecording } from "../hooks/useDiaryRecording";
import { useDiarySubmission } from "../hooks/DiarySubmissionContext";
import { ServerDiaryAttachments } from "./ServerDiaryAttachments";
import type { DiaryLocationInput } from "../types/DiaryLocation";
import { ServerDiaryLocation } from "./ServerDiaryLocation";
import { MemoryDateField } from "./MemoryDateField";
import { DiaryWriteError } from "./DiaryWriteError";
import { DiaryLocationConsentSheet } from "./DiaryLocationConsentSheet";
import { locationPickStep, type LocationPickPurpose, saveAfterLocationCheck, type LocationConsentCheck, hasPhotoWithoutLocation, photoCandidateLookup, savesLocation, photoAutoDefault, photoCandidateFor, rememberPhotoCandidate, submissionAutomaticCandidate, submittedLocation, diaryShareLocationKey, type PhotoCandidateMemory } from "../utils/photoAutoLocation";
import styles from "../../shell/components/Workspace.module.css";
import editorStyles from "./JournalEditor.module.css";

/** 로딩 분기보다 위에서 유지된다. 같은 아이 재확인 때도 입력·기대 버전을 보존한다. */
export function ServerDiaryWriter({ petId, diaryId }: { petId: string; diaryId?: string }) {
  const app = useApp();
  const selection = useSelectedPetContext();
  const { state } = selection;
  const [confirmedPet, setConfirmedPet] = useState(() => state.status === "ready" && state.pet?.id === petId ? state.pet : null);
  const router = useRouter(), search = useSearchParams();
  const confirmNavigation = useConfirmNavigation();
  const scope = useDiaryReadScope();
  const initialDate = search.get("date") ?? today();
  const [draft, setDraft] = useState<DiaryDraft>(() => ({ title: "", content: "", recordedDate: initialDate }));
  const [baseline, setBaseline] = useState(draft);
  const [record, setRecord] = useState<DiaryReadEntry | null>(null);
  const [location, setLocation] = useState<DiaryLocationInput | undefined>();
  const [locationRevision, setLocationRevision] = useState(0);
  const [loadError, setLoadError] = useState("");
  const [retry, setRetry] = useState(0);
  const [validation, setValidation] = useState("");
  const [saved, setSaved] = useState(false);
  const mutation = useDiaryMutation(petId, diaryId ? "edit" : "create");
  const conflictReview = useDiaryConflictReview(record, mutation.reviewEditConflict);
  const uploads = useDiaryAttachments(petId);
  const voice = useDiaryRecording(petId);
  const { submission, remember, knownIds } = useDiarySubmission();
  const consent = useDiaryConsent();
  const consentBlocked = consentBlocksEdit(consent.request, petId, diaryId, record?.attachments.map(file => file.assetId));
  const confirming = submission?.petId === petId;
  const ready = state.status === "ready" && state.pet?.id === petId;
  const effectiveLocation = location ?? record?.location;
  const checkAuto = effectiveLocation?.mode === "AUTO" && (location?.mode === "AUTO" || uploads.changed);
  // 위치정보에 동의한 회원이 새 일기에 위치가 남은 사진을 올리면 사진 위치를 기본으로 쓴다(#678-S4)
  const locationConsentRequired = app.account?.locationConsentRequired === true;
  const autoDefault = photoAutoDefault({ creating: !diaryId, value: location, consented: !locationConsentRequired, hasLocationPhoto: uploads.hasConsentedPhoto });
  const eligibleWithoutCandidate = uploads.hasConsentedPhoto || uploads.items.some(item => !item.removed && item.type === "IMAGE" && !!item.existing);
  const autoLocation = useDiaryAutoLocation({ petId, mode: (state.pet ?? confirmedPet)?.mode ?? "", diaryId, version: record?.version,
    ids: uploads.ids, enabled: photoCandidateLookup({ checkAuto, autoDefault, consentRequired: locationConsentRequired }), explicitAuto: location?.mode === "AUTO", blocked: !ready || uploads.blocked || consentBlocked || conflictReview.busy,
    eligibleWithoutCandidate, attachmentRevision: uploads.compositionRevision, selectionRevision: locationRevision });
  // 이 첨부 조합에서 확인한 사진 위치. ✕ 뒤에도 지도 선택 창을 사진 위치에서 시작하는 데 쓴다(#678-S5)
  const [photoMemory, setPhotoMemory] = useState<PhotoCandidateMemory>(null);
  const rememberedPhoto = rememberPhotoCandidate(photoMemory, uploads.ids, autoLocation.candidate);
  if (rememberedPhoto !== photoMemory) setPhotoMemory(rememberedPhoto);
  // 위치정보 동의 시트(#678-S6). "다음에 할게요"를 누른 작성 화면에서는 위치 붙이기로 다시 띄우지 않는다
  const [consentSheet, setConsentSheet] = useState(false);
  const [consentDismissed, setConsentDismissed] = useState(false);
  const [consentBusy, setConsentBusy] = useState(false);
  const [consentError, setConsentError] = useState("");
  const [pickRequest, setPickRequest] = useState(0);
  // 시트를 띄운 까닭. 동의하면 막혔던 저장·확인을 다시 하거나, 지도를 열거나, 사진 위치로 바꾼다
  const [consentFor, setConsentFor] = useState<"save" | LocationPickPurpose>("pick");
  // "다음에 할게요" 뒤에 위치 붙이기를 누르면 지도 대신 동의가 필요하다는 안내를 보인다. 동의하면 사라진다
  const [consentNotice, setConsentNotice] = useState(false);
  // 이 작성 화면에서 동의했으면, 그 전에 올린 사진은 위치가 지워져 있다고 알린다(#716 리뷰)
  const [agreedHere, setAgreedHere] = useState(false);
  // 위치를 저장하거나 서버가 다시 계산하는 저장은 미동의면 동의하거나 위치를 빼야 보낸다. 보내기 직전에 서버의 동의 상태를 다시 읽는다(#716 리뷰)
  const outgoingLocation = submittedLocation(location, autoDefault, autoLocation.candidate);
  const withLocation = savesLocation({ sent: outgoingLocation, savedMode: record?.location?.mode, attachmentsChanged: uploads.changed });
  const recomputesOnly = withLocation && !outgoingLocation;
  const [locationSaveNotice, setLocationSaveNotice] = useState(false);
  const [locationSharingPolicy, setLocationSharingPolicy] = useState<boolean | "loading" | "failed">("loading");
  const [policyAttempt, setPolicyAttempt] = useState(0);
  const { diaryWrite } = app.dependencies;
  useEffect(() => {
    let current = true;
    const finish = (result: boolean | "failed") => {
      if (current) setLocationSharingPolicy(previous => previous === "loading" ? result : previous);
    };
    void diaryWrite.locationWritePolicy().then(finish, () => finish("failed"));
    return () => { current = false; };
  }, [diaryWrite, policyAttempt]);
  const [sharePreview, setSharePreview] = useState<DiarySharePreview>();
  const [confirmedShareLocation, setConfirmedShareLocation] = useState<string>();
  const [shareLoading, setShareLoading] = useState(false);
  const [shareError, setShareError] = useState("");
  const [revokeShare, setRevokeShare] = useState(false);
  const shareCandidate = diaryId ? undefined
    : diaryShareLocationKey(outgoingLocation, autoLocation.candidate, uploads.compositionRevision);
  const canRevokeShare = diaryId && record?.location && record.location.latitude !== null;
  const shareLocation = locationSharingPolicy === false ? shareCandidate : undefined;
  const canOfferShare = shareLocation !== undefined;
  const shareChecked = canOfferShare && confirmedShareLocation === shareLocation;
  if (confirmedShareLocation !== undefined && !shareChecked) setConfirmedShareLocation(undefined);
  const shareToken = diaryId ? (revokeShare && locationSharingPolicy === false ? "" : undefined)
    : canOfferShare && shareChecked ? sharePreview?.token ?? undefined : undefined;
  // 동의 확인부터 저장까지 한 번의 제출이다. 확인하는 동안 편집과 다시 저장을 잠그고, 그래도 입력이 바뀌면 그 제출을 버린다(#716 리뷰)
  const [checkingConsent, setCheckingConsent] = useState(false);
  const checking = useRef(false);
  const submitting = mutation.busy || checkingConsent;
  // 반려동물·계정·일기가 바뀌어도 입력이 바뀐 것으로 본다. 화면을 떠나면(언마운트) 대기 중인 제출은 저장을 보내지 않는다
  const inputKey = JSON.stringify({ petId, accountId: app.account?.id, diaryId, draft, ids: uploads.ids, changed: uploads.changed, location, outgoingLocation, shareToken });
  const latestInput = useRef(inputKey);
  useEffect(() => { latestInput.current = inputKey; }, [inputKey]);
  const mounted = useRef(true);
  // "저장하지 않고 나가기"를 확정하면 화면 전환이 끝나기 전이라도 대기 중인 제출을 버린다. 새로 저장을 누르면 다시 false다(#716 리뷰)
  const abandoned = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const strippedPhotoNotice = agreedHere && hasPhotoWithoutLocation(uploads.items);
  // 서버가 저장·후보 조회에서 동의가 필요하다고 하면 입력을 지키고 시트를 띄운다
  const consentFailure = mutation.failure === "location-consent" || autoLocation.error === "location-consent";
  const [shownConsentFailure, setShownConsentFailure] = useState(false);
  if (consentFailure !== shownConsentFailure) { setShownConsentFailure(consentFailure); if (consentFailure) { setConsentSheet(true); setConsentFor("save"); } }
  const dirty = !saved && (JSON.stringify(draft) !== JSON.stringify(baseline) || location !== undefined || uploads.changed || shareToken !== undefined || voice.recording || voice.requesting || !!voice.clip);
  // 동의를 확인하는 동안은 입력이 그대로여도 미저장으로 등록해, 어떤 경로로 나가든 나가기 확정을 거치게 한다
  useUnsavedChanges(dirty || checkingConsent, () => { abandoned.current = true; });
  // 접근 상실에는 숨김만 하지 않고 메모리의 초안/상세를 즉시 폐기한다.
  const { subscribe, getSnapshot } = selection;
  useLayoutEffect(() => subscribe(() => {
    const next = getSnapshot();
    if (next.status === "ready" && next.pet?.id === petId) { setConfirmedPet(next.pet); return; }
    if (!["forbidden", "missing", "session-lost"].includes(next.status) && (next.requestedId === null || next.requestedId === petId)) return;
    const empty = { title: "", content: "", recordedDate: today() };
    setConfirmedPet(null); setDraft(empty); setBaseline(empty); setRecord(null); setLocation(undefined);
    setLoadError(""); setValidation(""); setSaved(false);
    setSharePreview(undefined); setConfirmedShareLocation(undefined); setRevokeShare(false);
  }), [subscribe, getSnapshot, petId]);
  const initializeAttachments = uploads.initialize;
  useEffect(() => {
    if (!ready || !diaryId || record) return;
    let active = true;
    const ticket = scope.begin("diary-edit-load");
    if (!ticket) return;
    void app.dependencies.diaryRead.get(petId, diaryId).then((entry) => {
      if (!active || !scope.isCurrent(ticket)) return;
      const input = { title: entry.title ?? "", content: entry.content, recordedDate: entry.recordedDate };
      setRecord(entry); setDraft(input); setBaseline(input); setLoadError("");
      initializeAttachments(entry.attachments);
    }).catch((cause) => {
      const accepted = scope.reject(ticket, classifyDiaryReadFailure(cause));
      if (active && accepted) setLoadError(cause instanceof Error ? cause.message : "기록을 불러오지 못했어요.");
    });
    return () => { active = false; scope.cancel("diary-edit-load"); };
  }, [app.dependencies.diaryRead, diaryId, petId, ready, record, retry, scope, initializeAttachments]);
  // 한 번 폐기한 초안은 재접근 성공 시 새 작성/최신 편집 데이터로 시작한다.
  const pet = ready ? state.pet : confirmedPet;
  if (!pet) return <><ServerPetStatus />{state.status === "forbidden" && <button type="button" className="button secondary" onClick={() => void selection.confirm(petId)}>접근 다시 확인</button>}</>;
  if (consentBlocked) return <div role="status"><p>사진 위치 사용 결과를 확인한 뒤 기록을 다듬을 수 있어요.</p><Link href={`/pets/${petId}/diary/${consent.request!.diaryId}`}>위치 사용 결과 확인하기</Link></div>;
  if (diaryId && !record) return <div role={loadError ? "alert" : "status"}>{loadError || "기록을 불러오고 있어요…"}{loadError && <button className="button secondary" onClick={() => setRetry(v => v + 1)}>다시 시도</button>}<Link href={`/pets/${petId}/diary`}>다이어리</Link></div>;
  if (record && !diaryActions(app.account!.id, pet.accessRole === "OWNER", record).edit) return <div role="alert">직접 남긴 기록만 다듬을 수 있어요.<Link href={`/pets/${petId}/diary/${diaryId}`}>기록 보기</Link></div>;
  function change(field: keyof DiaryDraft, value: string) { setSaved(false); setDraft(old => ({ ...old, [field]: value })); setValidation(""); }
  async function reviewShare() {
    const ticket = scope.begin("diary-share-preview");
    if (!ticket) return;
    setShareLoading(true); setShareError(""); setConfirmedShareLocation(undefined); setSharePreview(undefined);
    try {
      const preview = await app.dependencies.diaryWrite.sharePreview(petId);
      if (mounted.current && scope.isCurrent(ticket)) setSharePreview(preview);
    } catch {
      if (mounted.current && scope.isCurrent(ticket)) setShareError("가족 목록을 확인하지 못했어요. 다시 시도해 주세요.");
    } finally {
      if (mounted.current) setShareLoading(false);
    }
  }
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (shareLoading || checking.current || consentBlocked || !ready || mutation.busy || conflictReview.busy || confirming || uploads.blocked || autoLocation.blocked || voice.recording || voice.requesting || voice.clip) return;
    if ((checkAuto || autoDefault) && (document.hidden || !navigator.onLine)) return;
    const error = diaryDraftError(draft, today(), uploads.count > 0);
    if (error) { setValidation(error); return; }
    const sent = outgoingLocation;
    const snapshot = { petId, accountId: app.account!.id, diaryId, version: record?.version, draft: { ...draft }, ids: [...uploads.ids], knownDiaryIds: knownIds(), previousLocation: record?.location ? { ...record.location } : record?.location, attachmentsChanged: uploads.changed, location: sent ? { ...sent } : undefined, automaticCandidate: submissionAutomaticCandidate(sent, checkAuto, autoLocation.candidate) };
    abandoned.current = false;
    if (withLocation) { checking.current = true; setCheckingConsent(true); }
    let proof: Awaited<ReturnType<typeof diaryWrite.locationWriteProof>> | undefined;
    let step: Awaited<ReturnType<typeof saveAfterLocationCheck>>;
    try {
      step = await saveAfterLocationCheck({ withLocation, consentNow: async () => {
        const consent = await locationConsentNow();
        if (consent !== "consented" || !mounted.current || abandoned.current) return consent;
        try {
          proof = await diaryWrite.locationWriteProof(petId);
          if (proof.memberId !== snapshot.accountId) return "other-member";
          if (mounted.current && !abandoned.current) setLocationSharingPolicy(proof.accountBased);
          return "consented";
        } catch (cause) {
          if (diaryWriteFailure(cause, diaryId ? "edit" : "create") === "location-consent") return "required";
          throw cause;
        }
      }, inputKey: () => latestInput.current, active: () => mounted.current && !abandoned.current, save: () =>
      mutation.run(() => {
        uploads.markSubmitted();
        const legacyShare = proof?.accountBased ? undefined : shareToken;
        const locationProof = proof?.token ?? undefined;
        return diaryId && record
          ? diaryWrite.edit(petId, diaryId, record.version, draft, uploads.changed ? uploads.ids : undefined, sent, legacyShare, locationProof)
          : diaryWrite.create(petId, draft, uploads.ids, sent, legacyShare, autoLocation.candidate, locationProof);
      }, (entry) => {
        remember(null); setSaved(true); setBaseline(draft);
        router.replace(`/pets/${petId}/diary/${entry.diaryId}`);
      }, () => remember(snapshot), (failure) => {
        uploads.releaseSubmitted(snapshot.ids);
        if (failure === "location-share-conflict") {
          setConfirmedShareLocation(undefined);
          setSharePreview(undefined);
          if (snapshot.location?.mode === "AUTO") autoLocation.retry();
        }
      }) });
    } catch {
      if (mounted.current) setValidation("일기 위치 저장을 확인하지 못했어요. 잠시 뒤 다시 저장하거나 위치를 빼고 저장해 주세요.");
      return;
    } finally {
      checking.current = false;
      if (mounted.current) setCheckingConsent(false);
    }
    if (step === "changed") setValidation("동의 상태를 확인하는 동안 내용이 바뀌었어요. 다시 저장해 주세요.");
    if (step === "account") setValidation("로그인한 계정이 바뀌어 이 내용을 저장하지 않았어요. 화면을 새로 고친 뒤 다시 확인해 주세요.");
    if (step === "consent") {
      setLocationSaveNotice(true); setConsentFor("save");
      if (!consentDismissed) openConsentSheet();
    }
  }
  // 위치를 저장하는 요청을 보내기 직전에 서버의 지금 동의 상태를 읽는다. 다른 기기에서 철회했으면 화면의 계정도 갱신한다(#716 리뷰)
  // 응답이 없거나 초안을 쓴 회원이 아니면(다른 탭에서 계정을 바꿈) 그 회원의 동의로 이 초안을 저장하지 않는다
  async function locationConsentNow(): Promise<LocationConsentCheck> {
    if (locationConsentRequired) return "required";
    const writer = app.account?.id;
    const current = await app.dependencies.member.current();
    if (!current || current.id !== writer) return "other-member";
    if (!current.locationConsentRequired) return "consented";
    void app.reloadAccount().catch(() => undefined);
    return "required";
  }
  // 지도 선택과 "사진 위치 사용"은 같은 동의 단계를 거친다(#678-S6)
  function beforePick(purpose: LocationPickPurpose) {
    const step = locationPickStep(locationConsentRequired, consentDismissed);
    if (step === "open") return false;
    setConsentFor(purpose);
    if (step === "blocked") { setConsentNotice(true); return true; }
    openConsentSheet();
    return true;
  }
  function openConsentSheet() { setConsentError(""); setConsentSheet(true); }
  function changeLocation(value: DiaryLocationInput | undefined) { setConfirmedShareLocation(undefined); setSaved(false); setLocationRevision(n => n + 1); setLocation(value); }
  async function agreeLocation() {
    setConsentBusy(true); setConsentError("");
    try {
      await app.dependencies.member.agreeLocationConsent();
      await app.reloadAccount();
      setConsentSheet(false); setConsentNotice(false); setLocationSaveNotice(false); setAgreedHere(true);
      // 저장이나 사진 위치 확인이 막혔던 경우는 입력을 그대로 두고 다시 시도하게 한다. 위치 붙이기에서 띄웠으면 지도를 열고,
      // "사진 위치 사용"에서 띄웠으면 사진 위치로 바꾼다
      if (consentFor === "save") autoLocation.retry();
      else if (consentFor === "auto") changeLocation({ mode: "AUTO" });
      else setPickRequest(n => n + 1);
    } catch (cause) {
      setConsentError(cause instanceof Error ? cause.message : "동의를 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    } finally { setConsentBusy(false); }
  }
  function dismissConsent() { setConsentSheet(false); setConsentDismissed(true); setConsentError(""); }
  function inspect() {
    if (confirmNavigation()) { setSaved(true); router.push(`/pets/${petId}/diary${diaryId ? `/${diaryId}` : ""}`); }
  }
  function latest() {
    if (confirmNavigation()) { setSaved(true); router.replace(`/pets/${petId}/diary/${diaryId}`); }
  }
  return <>
    {!ready && <ServerPetStatus />}
    <div hidden={!ready}>
    <Link className="text-link" href={`/pets/${petId}/diary${diaryId ? `/${diaryId}` : ""}`}>← {diaryId ? "기록으로 돌아가기" : "다이어리"}</Link>
    <PageHeading title={diaryId ? "우리의 이야기 다듬기" : "다이어리 쓰기"} body="완벽한 문장보다 지금의 마음이면 충분해요." />
    <form onSubmit={submit} className={`${styles.editor} ${styles.diaryEditor} ${editorStyles.form}`}>
      <section className={styles.editorFields}>
        <fieldset disabled={!ready || conflictReview.busy || submitting || confirming} className={editorStyles.serverFields}>
          <div className={editorStyles.titleField}><label htmlFor="server-diary-title"><span>제목 <span className={editorStyles.required}>(필수)</span></span>
            <input id="server-diary-title" required aria-invalid={diaryTitleLength(draft.title) > 100} value={draft.title} onChange={e => change("title", e.target.value)} placeholder="오늘의 기억에 이름을 붙여 주세요" aria-describedby="server-title-count" />
          </label><small id="server-title-count">{diaryTitleLength(draft.title)} / 100자</small></div>
          <MemoryDateField value={draft.recordedDate} mode={pet.mode} onChange={date => change("recordedDate", date)} />
          <ServerDiaryLocation autoDefault={autoDefault} photo={photoCandidateFor(photoMemory, uploads.ids)} beforePick={beforePick} openRequest={pickRequest} attachmentsChanged={uploads.changed} auto={autoLocation} canUsePhotoLocation={uploads.items.some(item => !item.removed && item.type === "IMAGE" && (item.existing || item.useLocation))} petId={petId} mode={pet.mode} previous={record?.location} value={location} disabled={!ready || conflictReview.busy || submitting || confirming} onChange={changeLocation} />
          {locationSharingPolicy === "failed" && (shareCandidate !== undefined || canRevokeShare) && <p role="alert">
            위치 공유 설정을 불러오지 못했어요.{" "}
            <button type="button" className="text-link" onClick={() => {
              setLocationSharingPolicy("loading");
              setPolicyAttempt(attempt => attempt + 1);
            }}>공유 설정 다시 확인</button>
          </p>}
          {canOfferShare && <div>
            <button type="button" className="button secondary" disabled={shareLoading}
              onClick={() => void reviewShare()}>{shareLoading ? "가족 확인 중…" : "공유할 가족 확인"}</button>
            {sharePreview?.token && <>
              <ul>{sharePreview.recipients.map(member => <li key={member.memberId}>
                {member.nickname ?? "가족"} ({member.tag ?? member.memberId})
              </li>)}</ul>
              <label><input type="checkbox" checked={shareChecked}
                onChange={event => setConfirmedShareLocation(event.target.checked ? shareLocation : undefined)} />
                이 다이어리의 지도를 표시된 가족과 공유할게요.
              </label>
            </>}
            {sharePreview && !sharePreview.token && <p role="status">지금은 지도를 가족에게 공유할 수 없어요.</p>}
            {shareError && <p role="alert">{shareError}</p>}
          </div>}
          {locationSharingPolicy === false && canRevokeShare && <label>
            <input type="checkbox" checked={revokeShare} onChange={event => setRevokeShare(event.target.checked)} />
            이 다이어리의 지도 가족 공유 해제
          </label>}
          {locationSaveNotice && withLocation && <p role="status">{recomputesOnly ? "사진을 바꾸면 일기 위치를 남은 사진에서 다시 골라요. " : ""}위치를 저장하려면 위치정보 이용에 동의해야 해요. 동의하거나 위치를 빼고 저장해 주세요. <button type="button" className="text-link" onClick={() => { setConsentFor("save"); openConsentSheet(); }}>동의하기</button> <button type="button" className="text-link" onClick={() => changeLocation({ mode: "NONE" })}>위치 빼기</button></p>}
          {consentNotice && locationConsentRequired && <p role="status">위치정보 이용에 동의해야 위치를 붙일 수 있어요. 위치 없이도 기록할 수 있어요. <button type="button" className="text-link" onClick={openConsentSheet}>동의하기</button></p>}
          {strippedPhotoNotice && <p role="status">동의 전에 올린 사진은 위치가 지워져 있어요. 다시 추가하면 촬영 위치를 쓸 수 있어요.</p>}
          <label htmlFor="server-diary-content">우리의 이야기</label>
          <textarea id="server-diary-content" value={draft.content} onChange={e => change("content", e.target.value)} rows={8} placeholder="오늘의 하루와 지금의 마음을 들려주세요." />
          <span className={styles.characterCount}>{draft.content.length.toLocaleString()} / 3,000</span>
        </fieldset>
        <ServerDiaryAttachments uploads={uploads} voice={voice} disabled={!ready || conflictReview.busy || submitting || confirming} acceptSelection={!conflictReview.busy && !submitting && !confirming} />

        {validation && <p className="error" role="alert">{validation}</p>}
        {conflictReview.message && <p role="status">{conflictReview.message}</p>}
        <DiaryWriteError reviewEdit={diaryId ? conflictReview.review : undefined} reviewing={conflictReview.busy} reviewFiles={!diaryId ? mutation.reviewCreateConflict : undefined} inspect={inspect} failure={mutation.failure} petId={petId} latest={diaryId ? latest : undefined} confirmAccess={() => void selection.confirm(petId)} />
        {confirming && !mutation.failure && <div className="error" role="status">저장 결과 확인이 필요해요.<button type="button" className="text-link" onClick={inspect}>저장 결과 확인</button></div>}
        <div className={styles.editorActions}>
          <Link className="button secondary" href={`/pets/${petId}/diary${diaryId ? `/${diaryId}` : ""}`}>취소</Link>
        <button className="button primary" disabled={!ready || conflictReview.busy || confirming || uploads.blocked || autoLocation.blocked || voice.recording || voice.requesting || !!voice.clip || submitting || shareLoading || mutation.failure === "forbidden" || mutation.failure === "missing" || mutation.failure === "conflict"} type="submit"><Icon name="check" size={17} />{submitting ? "저장하는 중…" : diaryId ? "수정한 이야기 저장" : "이 순간 저장하기"}</button>
        </div>
      </section>
    </form>
    {consentSheet && ready && <DiaryLocationConsentSheet busy={consentBusy} error={consentError} onAgree={() => void agreeLocation()} onDismiss={dismissConsent} />}
    </div>
  </>;
}
