"use client";
import { useCallback, useEffect, useLayoutEffect, useReducer, useRef, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { prepareVoice } from "../../media/utils/voiceInput";
import { preparePhoto } from "../../media/hooks/preparePhoto";
import { FILE_BYTES } from "../../media/utils/photoInput";
import { mediaFailure } from "../../media/api/mediaUploadApi";
import { movePhoto } from "@/lib/mediaAttachments";
import type { MediaUpload, AttachmentPurpose, ExistingAttachment } from "../../media/types/MediaUpload";

type Stage = "preparing" | "queued" | "uploading" | "checking" | "ready" | "failed" | "unknown" | "waiting";
export type AttachmentInput = {
  key: string; name: string; type: "IMAGE" | "AUDIO"; stage: Stage;
  existing?: ExistingAttachment; file?: File; asset?: MediaUpload;
  useLocation?: boolean; localUrl?: string; message?: string; removed?: boolean; started?: number; polls?: number;
};
export function useDiaryAttachments(petId: string, purpose: AttachmentPurpose = "DIARY_ATTACHMENT") {
  const app = useApp(), selection = useSelectedPetContext();
  const api = purpose === "DIARY_ATTACHMENT" ? app.dependencies.mediaUpload : app.dependencies.questionMediaUpload;
  const accountId = app.account!.id, generation = app.sessionGeneration;
  // 위치정보에 동의한 회원의 다이어리 사진은 위치를 남긴 원본을, 아니면 위치를 지운 사본을 보낸다(#678-S1·S6)
  const keepLocation = purpose === "DIARY_ATTACHMENT" && app.account?.locationConsentRequired !== true;
  const { reloadAccount } = app;
  const [baseline, setBaseline] = useState<string[]>([]);
  const { isHttpSessionCurrent } = app;
  const { expire } = selection;
  const [items, setItems] = useState<AttachmentInput[]>([]), [notice, setNotice] = useState("");
  const [foreground, setForeground] = useState(true);
  const [compositionRevision, reviseComposition] = useReducer((n: number) => n + 1, 0);
  const [queueVersion, wakeQueue] = useReducer((n: number) => n + 1, 0);
  const latest = useRef<AttachmentInput[]>([]), submitted = useRef(new Set<string>());
  const active = useRef(false), epoch = useRef(0), serial = useRef(0), sending = useRef(false);
  const controllers = useRef(new Set<AbortController>()), checks = useRef(new Set<string>());
  const { getSnapshot, subscribe } = selection;
  const sessionCurrent = useCallback(() => isHttpSessionCurrent(accountId, generation), [isHttpSessionCurrent, accountId, generation]);
  const valid = useCallback((token: number) => {
    const state = getSnapshot();
    return active.current && token === epoch.current && sessionCurrent() && state.requestedId === petId && !["forbidden", "missing", "session-lost"].includes(state.status);
  }, [getSnapshot, petId, sessionCurrent]);
  const ready = useCallback(() => getSnapshot().status === "ready" && getSnapshot().pet?.id === petId && sessionCurrent(), [getSnapshot, petId, sessionCurrent]);
  const publish = useCallback((next: AttachmentInput[]) => { latest.current = next; if (active.current) { setItems(next); reviseComposition(); } }, []);
  const update = useCallback((key: string, patch: Partial<AttachmentInput>) => publish(latest.current.map(item => item.key === key ? { ...item, ...patch } : item)), [publish]);
  const report = useCallback((cause: unknown) => {
    const failure = mediaFailure(cause);
    if (failure.expired && sessionCurrent()) expire();
    return failure.message;
  }, [expire, sessionCurrent]);
  const cancelUnused = useCallback((assetId: string) => {
    if (submitted.current.has(assetId) || !ready()) return;
    void api.cancel(petId, assetId).catch(cause => {
      report(cause);
      if (active.current) setNotice("화면에서는 제거했어요. 서버 파일 정리를 확인하지 못해 만료 정리에 맡겨요.");
    });
  }, [api, petId, ready, report]);
  const dispose = useCallback(() => {
    active.current = false; epoch.current++;
    controllers.current.forEach(c => c.abort());
    for (const item of latest.current) { if (item.localUrl) URL.revokeObjectURL(item.localUrl); if (!item.existing && item.asset) cancelUnused(item.asset.assetId); }
    latest.current = [];
  }, [cancelUnused]);
  useLayoutEffect(() => { active.current = true; return dispose; }, [dispose]);
  useLayoutEffect(() => subscribe(() => {
    const state = getSnapshot();
    if (["forbidden", "missing", "session-lost"].includes(state.status) || (state.requestedId && state.requestedId !== petId)) {
      epoch.current++; controllers.current.forEach(c => c.abort());
      latest.current.forEach(item => { if (item.localUrl) URL.revokeObjectURL(item.localUrl); });
      setBaseline([]); submitted.current.clear(); publish([]); setNotice("");
    }
  }), [subscribe, getSnapshot, petId, publish]);
  useEffect(() => {
    const visibility = () => setForeground(document.visibilityState === "visible" && navigator.onLine);
    document.addEventListener("visibilitychange", visibility); window.addEventListener("online", visibility); window.addEventListener("offline", visibility);
    return () => { document.removeEventListener("visibilitychange", visibility); window.removeEventListener("online", visibility); window.removeEventListener("offline", visibility); };
  }, []);
  const initialize = useCallback((files: ExistingAttachment[]) => {
    setBaseline(files.map(file => file.assetId));
    publish(files.map(file => ({ key: `existing-${file.assetId}`, name: file.type === "IMAGE" ? "기존 사진" : "기존 목소리", type: file.type, stage: "ready", existing: file })));
  }, [publish]);
  async function add(files: File[], type: "IMAGE" | "AUDIO") {
    // 파일 선택 창 복귀의 같은 아이 재확인 중에도 선택은 메모리에 보존한다. 전송은 ready 이후다.
    if (!valid(epoch.current)) return;
    setNotice("");
    if (latest.current.filter(i => !i.removed).length + files.length > 5) { setNotice("사진과 목소리를 합쳐 5개까지 추가할 수 있어요."); return; }
    const token = epoch.current;
    const reserved = files.map(original => ({ key: `new-${++serial.current}`, original, useLocation: keepLocation && type === "IMAGE" }));
    publish([...latest.current, ...reserved.map(({ key, original }) => ({ key, name: original.name, type, stage: "preparing" as const }))]);
    for (const { key, original, useLocation } of reserved) {
      if (!valid(token)) return;
      if (!latest.current.some(i => i.key === key)) continue;
      try {
        if (!original.size || original.size > FILE_BYTES) throw Error("파일당 최대 15MB까지 추가할 수 있어요.");
        const file = type === "IMAGE" ? await preparePhoto(original, useLocation) : await prepareVoice(original);
        if (!valid(token)) return;
        if (!latest.current.some(i => i.key === key)) continue;
        update(key, { file, useLocation, name: file.name, localUrl: URL.createObjectURL(file), stage: "queued" });
      } catch (cause) { if (valid(token)) update(key, { stage: "failed", message: cause instanceof Error ? cause.message : "파일을 처리하지 못했어요." }); }
    }
  }
  const applyStatus = useCallback((key: string, asset: MediaUpload, manual = false) => {
    if (asset.status === "READY") {
      const image = latest.current.find(item => item.key === key);
      // A prepared photo stays visible while and after the server checks the upload.
      const localUrl = purpose === "QUESTION_ANSWER_ATTACHMENT" && image?.type === "IMAGE" ? image.localUrl : undefined;
      if (!localUrl && image?.localUrl) URL.revokeObjectURL(image.localUrl);
      update(key, { asset, stage: "ready", file: undefined, localUrl, message: undefined });
    }
    else if (["UPLOADING", "PROCESSING"].includes(asset.status)) update(key, { asset, stage: "checking", message: asset.status === "UPLOADING" ? "서버에서 파일 전송을 확인하고 있어요…" : undefined, ...(manual ? { started: Date.now(), polls: 0 } : {}) });
    else if (asset.status === "PENDING") update(key, { asset, stage: "waiting", message: "전송 상태를 확인했어요. 다시 전송할 수 있어요." });
    else if (asset.failureReason === "LOCATION_METADATA_NOT_ALLOWED") {
      // 다른 기기에서 위치정보 동의를 철회해 원본을 받지 않았다. 계정을 다시 읽어 다음 사진부터 위치를 지운 사본을 보낸다
      update(key, { asset, stage: "failed", message: "위치정보 동의 상태가 바뀌었어요. 이 사진을 지우고 다시 추가해 주세요." });
      void reloadAccount().catch(() => undefined);
    }
    else update(key, { asset, stage: "failed", message: asset.status === "REJECTED" ? "파일 검증을 통과하지 못했어요. 다른 파일을 선택해 주세요." : "이 파일을 이용할 수 없어요. 다시 추가해 주세요." });
  }, [update, reloadAccount, purpose]);
  const check = useCallback(async (item: AttachmentInput, manual = false) => {
    const current = latest.current.find(i => i.key === item.key);
    if (!active.current || document.hidden || !navigator.onLine || !ready() || !current?.asset || !["checking", "unknown"].includes(current.stage) || checks.current.has(item.key)) return;
    item = current;
    if (!item.polls) update(item.key, { started: Date.now() });
    const token = epoch.current, controller = new AbortController(); checks.current.add(item.key); controllers.current.add(controller);
    try {
      const asset = await api.get(petId, item.asset!.assetId, controller.signal, item.type);
      if (valid(token) && latest.current.some(i => i.key === item.key)) { update(item.key, { polls: (item.polls ?? 0) + 1 }); applyStatus(item.key, asset, manual); }
    } catch (cause) { const message = report(cause); if (valid(token)) update(item.key, { stage: "unknown", message }); }
    finally { checks.current.delete(item.key); controllers.current.delete(controller); }
  }, [ready, api, petId, valid, update, applyStatus, report]);
  const start = useCallback(async (item: AttachmentInput) => {
    const current = latest.current.find(i => i.key === item.key);
    if (!active.current || document.hidden || !navigator.onLine || !ready() || sending.current || !current?.file || !["queued", "waiting"].includes(current.stage)) return;
    item = current;
    const token = epoch.current, controller = new AbortController(); controllers.current.add(controller); sending.current = true;
    update(item.key, { stage: "uploading", message: undefined });
    let asset = item.asset;
    try {
      if (!asset) asset = await api.create(petId, item.file!, controller.signal, item.useLocation === true);
      if (!valid(token)) return;
      if (!latest.current.some(i => i.key === item.key)) { cancelUnused(asset.assetId); return; }
      update(item.key, { asset });
      if (document.hidden || !navigator.onLine || !ready()) {
        update(item.key, { stage: "checking", started: undefined, polls: 0, message: "화면에 돌아오면 파일 상태부터 확인해요." });
        return;
      }
      if (asset.status === "PENDING" && Date.parse(asset.expiresAt) <= Date.now()) { update(item.key, { stage: "failed", message: "업로드 세션이 만료됐어요. 파일을 다시 추가해 주세요." }); return; }
      asset = await api.upload(petId, asset.assetId, item.file!, controller.signal);
      if (valid(token) && latest.current.some(i => i.key === item.key)) {
        update(item.key, { started: Date.now(), polls: 0 }); applyStatus(item.key, asset);
      }
    } catch (cause) {
      const message = report(cause), failure = mediaFailure(cause);
      if (valid(token) && latest.current.some(i => i.key === item.key)) {
        if (asset && failure.conflict) {
          update(item.key, { asset, stage: "checking", started: Date.now(), polls: 0, message: "서버가 받은 파일 상태를 확인하고 있어요…" });
          await check({ ...item, asset }, true);
        } else update(item.key, { asset, stage: failure.uncertain ? "unknown" : "failed", message: asset || !failure.uncertain ? message : "업로드 발급 결과를 확인하지 못했어요. 자동으로 다시 발급하지 않아요." });
      }
    } finally { sending.current = false; controllers.current.delete(controller); if (active.current) wakeQueue(); }
  }, [ready, update, api, petId, valid, cancelUnused, applyStatus, report, check]);
  useEffect(() => {
    if (!foreground || selection.state.status !== "ready") return;
    const timers = items.filter(i => !i.removed && i.stage === "checking" && (!(i.polls ?? 0) || Date.now() - (i.started ?? 0) < 120000)).map(i => setTimeout(() => void check(i), (i.polls ?? 0) < 10 ? 2000 : 5000));
    const next = items.find(i => !i.removed && i.stage === "queued");
    if (next) timers.push(setTimeout(() => void start(next), 0));
    return () => timers.forEach(clearTimeout);
  }, [items, foreground, selection.state.status, check, start, queueVersion]);
  function remove(key: string) {
    const item = latest.current.find(i => i.key === key); if (!item) return;
    setNotice("");
    if (item.existing) update(key, { removed: true });
    else {
      if (item.asset && submitted.current.has(item.asset.assetId)) { setNotice("저장 결과를 확인하기 전에는 이 파일을 삭제할 수 없어요."); return; }
      publish(latest.current.filter(i => i.key !== key)); if (item.localUrl) URL.revokeObjectURL(item.localUrl); if (item.asset) cancelUnused(item.asset.assetId);
    }
  }
  function restore(key: string) {
    if (latest.current.filter(i => !i.removed).length >= 5) { setNotice("5개까지 간직할 수 있어요. 새 파일을 먼저 제거해 주세요."); return; }
    update(key, { removed: false });
  }
  const visible = items.filter(i => !i.removed);
  const ids = visible.map(i => i.existing?.assetId ?? i.asset?.assetId).filter((id): id is string => !!id);
  const changed = visible.some(i => !i.existing) || JSON.stringify(ids) !== JSON.stringify(baseline);
  return { items, compositionRevision, notice, initialize, add, remove, restore, check: (item: AttachmentInput) => void check(item, true),
    movePhoto: (from: string, to: string) => {
      const next = movePhoto(latest.current, from, to, item => item.type === "IMAGE" && !item.removed ? item.key : undefined);
      if (next !== latest.current) publish(next);
    },
    retry: (item: AttachmentInput) => { if (item.stage === "waiting") void start(item); },
    hasConsentedPhoto: visible.some(i => i.type === "IMAGE" && i.useLocation === true && i.stage === "ready"),
    ids, changed, count: visible.length, blocked: visible.some(i => i.stage !== "ready"),
    markSubmitted: () => ids.forEach(id => submitted.current.add(id)),
    releaseSubmitted: (ids: string[]) => ids.forEach(id => submitted.current.delete(id)),
  };
}
