"use client";
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { useSelectedPetContext } from "../../pet/hooks/SelectedServerPet";
import { FILE_BYTES } from "../../media/utils/photoInput";

export function useDiaryRecording(petId: string) {
  const { getSnapshot, subscribe } = useSelectedPetContext();
  const [recording, setRecording] = useState(false), [requesting, setRequesting] = useState(false), [duration, setDuration] = useState(0), [error, setError] = useState("");
  const [clip, setClip] = useState<{ file: File; url: string } | null>(null);
  const active = useRef(false), token = useRef(0), owner = useRef(0), pending = useRef(false), recorder = useRef<MediaRecorder | null>(null), stream = useRef<MediaStream | null>(null), timer = useRef<ReturnType<typeof setInterval> | null>(null), clipUrl = useRef<string | null>(null);
  const release = useCallback(() => { stream.current?.getTracks().forEach(track => track.stop()); stream.current = null; if (timer.current) clearInterval(timer.current); timer.current = null; }, []);
  const discard = useCallback(() => { if (clipUrl.current) URL.revokeObjectURL(clipUrl.current); clipUrl.current = null; setClip(null); }, []);
  const stop = useCallback(() => { if (recorder.current?.state === "recording") recorder.current.stop(); release(); }, [release]);
  const dispose = useCallback(() => { active.current = false; token.current++; owner.current++; stop(); if (clipUrl.current) URL.revokeObjectURL(clipUrl.current); }, [stop]);
  useLayoutEffect(() => { active.current = true; return dispose; }, [dispose]);
  useLayoutEffect(() => subscribe(() => {
    const state = getSnapshot();
    if (state.status !== "ready") { token.current++; pending.current = false; setRequesting(false); stop(); }
    if (["forbidden", "missing", "session-lost"].includes(state.status) || (state.requestedId && state.requestedId !== petId)) { owner.current++; discard(); setRecording(false); setError(""); setDuration(0); }
  }), [subscribe, getSnapshot, petId, stop, discard]);
  useEffect(() => {
    const visibility = () => { if (document.visibilityState !== "visible") { token.current++; pending.current = false; setRequesting(false); stop(); } };
    document.addEventListener("visibilitychange", visibility);
    return () => document.removeEventListener("visibilitychange", visibility);
  }, [stop]);
  async function start(): Promise<boolean> {
    if (!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder) { setError("이 환경에서는 녹음 대신 음성 파일을 선택해 주세요."); return false; }
    if (pending.current || recorder.current?.state === "recording" || getSnapshot().status !== "ready" || getSnapshot().pet?.id !== petId) return true;
    const epoch = ++token.current, ownership = owner.current; pending.current = true; setRequesting(true); setError("");
    try {
      const nextStream = await navigator.mediaDevices.getUserMedia({ audio: true });
      if (!active.current || epoch !== token.current || getSnapshot().status !== "ready" || document.hidden) { nextStream.getTracks().forEach(t => t.stop()); return true; }
      stream.current = nextStream;
      const mime = ["audio/webm;codecs=opus", "audio/ogg;codecs=opus", "audio/mp4;codecs=mp4a.40.2", "audio/mp4"].find(type => MediaRecorder.isTypeSupported(type));
      if (!mime) { release(); setError("지원하는 녹음 형식이 없어요. 음성 파일을 선택해 주세요."); return false; }
      const next = new MediaRecorder(nextStream, { mimeType: mime }), chunks: BlobPart[] = [];
      let bytes = 0, tooLarge = false;
      recorder.current = next; discard(); setDuration(0);
      next.ondataavailable = event => {
        if (event.data.size) { bytes += event.data.size; chunks.push(event.data); }
        if (bytes > FILE_BYTES) { tooLarge = true; if (next.state === "recording") next.stop(); release(); }
      };
      next.onerror = () => { tooLarge = true; if (next.state === "recording") next.stop(); release(); if (active.current) { setRecording(false); setError("녹음을 마치지 못했어요. 다시 시도해 주세요."); } };
      next.onstop = () => {
        if (recorder.current !== next) { nextStream.getTracks().forEach(t => t.stop()); return; }
        release();
        const state = getSnapshot();
        if (!active.current || ownership !== owner.current || ["forbidden", "missing", "session-lost"].includes(state.status) || state.requestedId !== petId) return;
        setRecording(false);
        const blob = new Blob(chunks, { type: next.mimeType }), base = blob.type.split(";")[0];
        if (tooLarge || !blob.size || blob.size > FILE_BYTES || !["audio/mp4", "audio/webm", "audio/ogg", "audio/mpeg"].includes(base)) { setError("녹음이 비어 있거나 15MB를 넘어요. 다시 녹음해 주세요."); return; }
        const ext = base === "audio/mp4" ? "m4a" : base === "audio/mpeg" ? "mp3" : base.split("/")[1];
        const file = new File([blob], `목소리.${ext}`, { type: blob.type });
        if (clipUrl.current) URL.revokeObjectURL(clipUrl.current);
        clipUrl.current = URL.createObjectURL(file); setClip({ file, url: clipUrl.current });
      };
      next.start(500); setRecording(true);
      const started = Date.now();
      timer.current = setInterval(() => { const seconds = Math.floor((Date.now() - started) / 1000); setDuration(seconds); if (seconds >= 300) stop(); }, 250);
    } catch { release(); if (active.current && epoch === token.current) setError("마이크를 사용할 수 없어요. 권한을 확인하거나 음성 파일을 선택해 주세요."); }
    finally { if (epoch === token.current) { pending.current = false; if (active.current) setRequesting(false); } }
    return true;
  }
  return { recording, requesting, clip, duration, error, start, stop, discard };
}
