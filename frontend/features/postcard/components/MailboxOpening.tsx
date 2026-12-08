"use client";

import Link from "next/link";
import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import styles from "./MailboxOpening.module.css";

const deliveryDuration = 2650;
const envelopeOpeningDuration = 1050;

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
    const timer = window.setTimeout(() => setIntro(false), motion.matches ? 0 : deliveryDuration);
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
      style={{ "--delivery-duration": `${deliveryDuration}ms`, "--envelope-opening-duration": `${envelopeOpeningDuration}ms` } as CSSProperties}
      data-phase={intro ? "intro" : opening ? "opening" : "ready"}>
      <div className={styles.scene}>
        <Link className={styles.album} href={archiveHref}>
          <Icon name="book" size={19} /> 엽서 앨범
        </Link>
        <div className={styles.scenery} aria-hidden="true">
          <div className={styles.garden}>
            <div className={styles.closedDoor} />
          </div>
        </div>
        <div className={styles.art} aria-hidden="true">
          <div className={styles.envelope}>
            <div className={styles.envelopeArtwork} />
            {opening && <div className={styles.envelopeInterior}>
              <div className={styles.envelopeLining} />
              <div className={styles.envelopeFlap} />
              <div className={styles.envelopeCard}><Icon name="leaf" size={22} /></div>
              <div className={styles.envelopePocket} />
            </div>}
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
    const timer = window.setTimeout(finish, envelopeOpeningDuration);
    signal.addEventListener("abort", finish, { once: true });
    function finish() {
      window.clearTimeout(timer);
      signal.removeEventListener("abort", finish);
      resolve();
    }
  });
}
