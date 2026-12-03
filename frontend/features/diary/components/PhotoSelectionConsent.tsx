"use client";
import { useEffect, useId, useRef, useState, type RefObject } from "react";
import { PHOTO_LOCATION_NOTICE } from "../../media/types/PhotoLocationConsent";
import styles from "./ServerDiaryAttachments.module.css";

/** 확정 전에는 파일을 네트워크 발급/전송 대기열에 넣지 않는다. */
export function PhotoSelectionConsent({ files, opener, close, confirm }: {
  files: File[]; opener: RefObject<HTMLButtonElement | null>; close: () => void;
  confirm: (choices: boolean[]) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null), title = useId(), notice = useId();
  const [choices, setChoices] = useState(() => files.map(() => false));
  useEffect(() => {
    const element = dialog.current, overflow = document.body.style.overflow, target = opener.current;
    element?.showModal(); document.body.style.overflow = "hidden";
    return () => { element?.close(); document.body.style.overflow = overflow; if (target?.isConnected) target.focus(); };
  }, [files, opener]);
  return <dialog ref={dialog} className={styles.consent} aria-labelledby={title} aria-describedby={notice} onCancel={event => { event.preventDefault(); close(); }}>
    <header className={styles.buttons}><h2 id={title}>사진을 어떻게 간직할까요?</h2><button type="button" aria-label="사진 선택 닫기" onClick={close}>×</button></header>
    <p id={notice} className={styles.notice}>{PHOTO_LOCATION_NOTICE}</p>
    <ul className={styles.list} aria-label="선택한 사진의 위치 동의">
      {files.map((file, index) => <li key={index} className={styles.item}>
        <SelectedPhoto file={file} index={index} />
        <span className={styles.name}>{file.name}</span>
        <label><input type="checkbox" checked={choices[index]} onChange={event => setChoices(old => old.map((value, i) => i === index ? event.target.checked : value))} /> 사진의 촬영 위치 사용에 동의해요</label>
      </li>)}
    </ul>
    <button type="button" className="button full" onClick={() => confirm([...choices])}>선택한 사진 추가</button>
  </dialog>;
}

function SelectedPhoto({ file, index }: { file: File; index: number }) {
  const host = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const image = new window.Image(), url = URL.createObjectURL(file);
    image.src = url; image.alt = `${index + 1}번째 선택 사진`;
    image.style.cssText = "width:100%;height:100%;object-fit:contain";
    host.current?.replaceChildren(image);
    return () => { image.remove(); URL.revokeObjectURL(url); };
  }, [file, index]);
  return <div ref={host} className={styles.image} />;
}
