"use client";

import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionLink } from "@/components/RecordAction";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./MailboxOpening.module.css";

export function MailboxOpening({ archiveHref, opening, children }: {
  archiveHref: string;
  opening: boolean;
  children: ReactNode;
}) {
  const [intro, setIntro] = useState(true);
  const content = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const motion = window.matchMedia("(prefers-reduced-motion: reduce)");
    const start = window.setTimeout(() => setIntro(!motion.matches), 0);
    const timer = window.setTimeout(() => setIntro(false), motion.matches ? 0 : 4100);
    return () => {
      window.clearTimeout(start);
      window.clearTimeout(timer);
    };
  }, []);

  useEffect(() => {
    if (intro) return;
    content.current?.focus({ preventScroll: true });
  }, [intro, opening]);

  return (
    <section className={styles.mailboxPage} aria-label="기억의 우체통"
      data-phase={intro ? "intro" : opening ? "opening" : "ready"}>
      <CollectionHeading title="기억의 우체통">
        <RecordActionLink href={archiveHref} icon="bookmark">보관함</RecordActionLink>
      </CollectionHeading>
      <div className={styles.scene}>
        <div className={styles.garden} aria-hidden="true" />
        <div className={styles.art} aria-hidden="true">
          <div className={styles.mailbox}><span /><i /></div>
          <div className={styles.envelope}>
            <div className={styles.insert}><Icon name="paw" size={28} /></div>
            <div className={styles.fold} />
            <div className={styles.flap} />
            <div className={styles.seal}><Icon name="leaf" size={19} /></div>
          </div>
        </div>
        {intro && <button className={styles.skip} type="button" onClick={() => setIntro(false)}>건너뛰기</button>}
      </div>
      {!intro && <div ref={content} tabIndex={-1} className={styles.content}>{children}</div>}
    </section>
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
