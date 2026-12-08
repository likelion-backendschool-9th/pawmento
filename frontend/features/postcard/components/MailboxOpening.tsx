"use client";

import Link from "next/link";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./MailboxOpening.module.css";

export function MailboxOpening({ archiveHref, gardenHref, opening, children }: {
  archiveHref: string;
  gardenHref: string;
  opening: boolean;
  children: ReactNode;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [intro, setIntro] = useState(true);
  const content = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    const motion = window.matchMedia("(prefers-reduced-motion: reduce)");
    const start = window.setTimeout(() => setIntro(!motion.matches), 0);
    const timer = window.setTimeout(() => setIntro(false), motion.matches ? 0 : 4100);
    return () => {
      window.clearTimeout(start);
      window.clearTimeout(timer);
      element?.close();
    };
  }, []);

  useEffect(() => {
    if (intro) return;
    if (opening) dialog.current?.scrollTo({ top: 0 });
    content.current?.focus({ preventScroll: true });
  }, [intro, opening]);

  return (
    <dialog ref={dialog} className={styles.dialog} data-mode="GARDEN"
      data-phase={intro ? "intro" : opening ? "opening" : "ready"} aria-label="기억의 우체통"
      onCancel={(event) => {
        event.preventDefault();
        dialog.current?.querySelector<HTMLAnchorElement>("[data-close]")?.click();
      }}>
      <div className={styles.garden} aria-hidden="true" />
      <div className={styles.scene}>
        <nav className={styles.controls} aria-label="우체통 메뉴">
          <Link href={archiveHref}><Icon name="bookmark" size={17} />엽서 보관함</Link>
          <Link href={gardenHref} data-close aria-label="우체통 닫기"><Icon name="close" size={22} /></Link>
        </nav>
        <div className={styles.art} aria-hidden="true">
          <div className={styles.mailbox}><span /><i /></div>
          <div className={styles.envelope}>
            <div className={styles.insert}><Icon name="paw" size={28} /></div>
            <div className={styles.fold} />
            <div className={styles.flap} />
            <div className={styles.seal}><Icon name="leaf" size={19} /></div>
          </div>
        </div>
        {intro ? (
          <button autoFocus className={styles.skip} type="button" onClick={() => setIntro(false)}>건너뛰기</button>
        ) : (
          <div ref={content} tabIndex={-1} className={styles.content}>{children}</div>
        )}
      </div>
    </dialog>
  );
}

export function MailboxWaiting({ children }: { children: ReactNode }) {
  return <div className={styles.waiting} role="status">
    <span aria-hidden="true"><Icon name="mail" size={24} /></span>
    <p>{children}</p>
  </div>;
}

// Keep a fast, successful request on the envelope for the opening motion only.
export function showEnvelopeOpening(signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    if (signal.aborted || window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      resolve();
      return;
    }
    const timer = window.setTimeout(finish, 1250);
    signal.addEventListener("abort", finish, { once: true });
    function finish() {
      window.clearTimeout(timer);
      signal.removeEventListener("abort", finish);
      resolve();
    }
  });
}
