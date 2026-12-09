"use client";
import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import type { DiaryReadAttachment } from "../types/DiaryRead";
import s from "./ServerDiary.module.css";

export function ServerDiaryAttachment({ file, index }: { file: DiaryReadAttachment; index: number }) {
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const audio = useRef<HTMLAudioElement>(null);
  useEffect(() => {
    const node = audio.current;
    return () => { if (node) { node.pause(); node.removeAttribute("src"); node.load(); } };
  }, [attempt]);
  if (!file.available || !file.contentUrl) return <p role="status">{index + 1}번째 첨부를 이용할 수 없어요.</p>;
  if (failed) return <div className={`error ${s.attachmentMessage}`} role="alert">첨부를 불러오지 못했어요.
    <button className="text-link" type="button" onClick={() => { setFailed(false); setAttempt((value) => value + 1); }}>첨부 다시 불러오기</button>
  </div>;
  return file.type === "IMAGE" ? <div className={s.image}>
    <Image key={attempt} src={file.contentUrl} alt={`${index + 1}번째 기록 사진`} fill unoptimized sizes="(max-width:480px) 90vw, 444px" onError={() => setFailed(true)} />
  </div> : <audio key={attempt} ref={audio} src={file.contentUrl} controls preload="none" aria-label={`${index + 1}번째 목소리`} onError={() => setFailed(true)} />;
}
