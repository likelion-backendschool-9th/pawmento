"use client";
import { useId } from "react";
import { allAgreed, consentLabel, toggleAll, toggleItem, type ConsentPolicy } from "../consent";
import styles from "./ConsentChecklist.module.css";

// 가입·동의 화면의 약관 체크 목록. 전체 동의, 항목별 체크, 본문 보기 링크 (#506-S11)
// 본문 페이지(/terms/*)는 작업 순서 6에서 만든다
export function ConsentChecklist({
  policy,
  checked,
  onChange,
}: {
  policy: ConsentPolicy;
  checked: ReadonlySet<string>;
  onChange: (next: ReadonlySet<string>) => void;
}) {
  const titleId = useId();
  return (
    <div className={styles.consent} role="group" aria-labelledby={titleId}>
      <p id={titleId} className={styles.title}>약관 동의</p>
      <label className={`${styles.row} ${styles.all}`}>
        <input type="checkbox" checked={allAgreed(policy, checked)} onChange={() => onChange(toggleAll(policy, checked))} />
        전체 동의
      </label>
      <ul className={styles.items}>
        {policy.items.map((item) => (
          <li key={item.item} className={styles.item}>
            <label className={styles.row}>
              <input type="checkbox" checked={checked.has(item.item)} onChange={() => onChange(toggleItem(checked, item.item))} />
              {consentLabel(item)}
            </label>
            {item.path && <a className={styles.view} href={item.path} target="_blank" rel="noopener noreferrer" aria-label={`${consentLabel(item)} 본문 보기(새 탭)`}>보기</a>}
          </li>
        ))}
      </ul>
    </div>
  );
}
