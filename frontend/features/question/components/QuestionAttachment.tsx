"use client";
import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import type { QuestionFile } from "../types/QuestionRead";
import s from "./QuestionHistory.module.css";
export function QuestionAttachment({ file, index }: { file: QuestionFile; index: number }) {
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const audio = useRef<HTMLAudioElement>(null);
  useEffect(() => { const node = audio.current; return () => { if (node) { node.pause(); node.removeAttribute("src"); node.load(); } }; }, [attempt]);
  if (!file.available || !file.contentUrl) return <p role="status">{index + 1}번째 첨부를 이용할 수 없어요.</p>;
  if (failed) return <div className="error" role="alert">첨부를 불러오지 못했어요. <button type="button" className="text-link" onClick={() => { setFailed(false); setAttempt(v => v + 1); }}>첨부 다시 불러오기</button></div>;
  return file.type === "IMAGE" ? <div className={s.photo}><Image key={attempt} src={file.contentUrl} alt={`${index + 1}번째 기억 사진`} width={800} height={600} unoptimized style={{ width: "100%", height: "auto" }} onError={() => setFailed(true)} /></div> : <audio key={attempt} ref={audio} src={file.contentUrl} controls preload="none" aria-label={`${index + 1}번째 목소리`} style={{ maxWidth: "100%" }} onError={() => setFailed(true)} />;
}
