"use client";
import { useRef, useState, useSyncExternalStore } from "react";
import { Icon } from "@/components/Icon";
import { today, formatDate } from "@/lib/date";
import { calendarMonth, hasMonthPicker, isCalendarMonth, shiftCalendarMonth, swipeMonthDirection } from "../utils/calendarMonth";
import calendarStyles from "./Calendar.module.css";
import styles from "../../shell/components/Workspace.module.css";

// 데스크톱 Firefox·macOS Safari처럼 월 선택 화면이 없는 브라우저에서는 보이는 연월 입력란을 쓴다.
const noSubscribe = () => () => {};
function supportsMonthInput() {
  const input = document.createElement("input");
  input.type = "month";
  return hasMonthPicker({ inputType: input.type, vendor: navigator.vendor ?? "", maxTouchPoints: navigator.maxTouchPoints ?? 0 });
}

// 월 선택기가 없을 때 쓰는 연월 입력. 입력 중인 값은 따로 두고, Enter나 포커스를 옮길 때 검사해 반영한다.
function MonthTextInput({ value, onCommit }: { value: string; onCommit: (month: string) => void }) {
  const [draft, setDraft] = useState(value);
  const commit = () => {
    if (isCalendarMonth(draft)) onCommit(draft);
    else setDraft(value);
  };
  return (
    <input className={calendarStyles.monthTextInput} type="text" inputMode="numeric" placeholder="YYYY-MM" maxLength={7}
      aria-label="보고 있는 연월 입력 (예: 2025-02)" value={draft}
      onChange={event => setDraft(event.target.value)}
      onBlur={commit}
      onKeyDown={event => {
        if (event.key === "Enter") { event.preventDefault(); commit(); }
        else if (event.key === "Escape") setDraft(value);
      }} />
  );
}

export function CalendarView({
  selected,
  onSelect,
  counts,
  month: shownMonth,
  onMonthChange,
  onToday,
}: {
  counts?: Record<string, number>;
  month?: string;
  onMonthChange?: (month: string) => void;
  onToday?: () => void;
  selected?: string;
  onSelect?: (date: string) => void;
}) {
  const current = today();
  // 서버 렌더링에서는 기본 선택기가 있다고 보고, 브라우저에서 다시 확인한다
  const nativeMonth = useSyncExternalStore(noSubscribe, supportsMonthInput, () => true);
  const [localMonth, setLocalMonth] = useState((selected ?? current).slice(0, 7));
  const month = shownMonth ?? localMonth;
  function setMonth(value: React.SetStateAction<string>) {
    const next = typeof value === "function" ? value(month) : value;
    if (onMonthChange) onMonthChange(next); else setLocalMonth(next);
  }
  const { year, month: num, first, days } = calendarMonth(month);
  const gesture = useRef<{ id: number; x: number; y: number } | null>(null);
  const dragged = useRef(false);
  function shift(delta: number) {
    setMonth(value => shiftCalendarMonth(value, delta));
  }
  return (
    <div
      className={`${styles.calendar} ${calendarStyles.calendar}`}
    >
      <div className={`${styles.calendarHeader} ${calendarStyles.header}`}>
        {nativeMonth ? (
          <label className={calendarStyles.monthLabel}>
            <span className={calendarStyles.monthText} aria-live="polite">{year}년 {num}월</span>
            <Icon name="calendar" size={16} />
            <input className={calendarStyles.monthInput} type="month" value={month} min="0001-01" max="9999-12"
              aria-label="보고 있는 연월 선택"
              onClick={event => {
                const input = event.currentTarget;
                try { input.showPicker?.(); } catch { input.focus(); }
              }}
              onChange={event => { if (isCalendarMonth(event.target.value)) setMonth(event.target.value); }} />
          </label>
        ) : (
          <div className={calendarStyles.monthLabel}>
            <span className={calendarStyles.monthText} aria-live="polite">{year}년 {num}월</span>
            {/* 다른 달로 옮기면 입력란도 그 달로 다시 채운다 */}
            <MonthTextInput key={month} value={month} onCommit={setMonth} />
          </div>
        )}
        <button type="button" className={calendarStyles.todayButton}
          aria-pressed={selected === current && month === current.slice(0, 7)}
          onClick={() => {
            if (onToday) { onToday(); return; }
            setMonth(current.slice(0, 7));
            if (selected !== current) onSelect?.(current);
          }} aria-label="오늘 날짜로 이동">오늘</button>
      </div>
      <div className={`${styles.calendarGrid} ${calendarStyles.grid}`} tabIndex={0} role="group" aria-label="달력 날짜 · 좌우로 넘겨 월 이동"
        onKeyDown={event => {
          if (event.target !== event.currentTarget) return;
          if (event.key === "ArrowLeft" || event.key === "ArrowRight") { event.preventDefault(); shift(event.key === "ArrowRight" ? 1 : -1); }
        }}
        onPointerDown={event => {
          if (!event.isPrimary || event.button !== 0) return;
          gesture.current = { id: event.pointerId, x: event.clientX, y: event.clientY };
          dragged.current = false;
        }}
        onPointerMove={event => {
          const start = gesture.current;
          if (!start || start.id !== event.pointerId) return;
          const dx = event.clientX - start.x, dy = event.clientY - start.y;
          if (Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy) * 1.25) {
            dragged.current = true;
            event.currentTarget.setPointerCapture(event.pointerId);
          }
        }}
        onPointerUp={event => {
          const start = gesture.current;
          gesture.current = null;
          if (!start || start.id !== event.pointerId) return;
          const direction = swipeMonthDirection(event.clientX - start.x, event.clientY - start.y);
          if (direction) { dragged.current = true; shift(direction); }
        }}
        onPointerCancel={() => { gesture.current = null; }}
        onClickCapture={event => {
          if (dragged.current && event.detail > 0) { event.preventDefault(); event.stopPropagation(); dragged.current = false; }
        }}>

        {["일", "월", "화", "수", "목", "금", "토"].map((day) => (
          <span className={styles.weekday} key={day}>
            {day}
          </span>
        ))}
        {Array.from({ length: first }, (_, i) => (
          <span key={`blank-${i}`} aria-hidden="true" />
        ))}
        {Array.from({ length: days }, (_, i) => {
          const day = String(i + 1).padStart(2, "0");
          const date = `${month}-${day}`;
          const count = counts?.[date] ?? 0;
          return (
            <button
              type="button"
              className={`${styles.calendarDay} ${calendarStyles.day} ${date === selected ? styles.selectedDay : ""}`}
              key={date}
              onClick={() => onSelect?.(date)}
              aria-label={`${formatDate(date)} ${counts ? `기록 ${count}개` : "기록 건수 확인 중"}`}
              aria-pressed={date === selected}
            >
              <span>{i + 1}</span>
              {count > 0 && <span className={calendarStyles.mark} aria-hidden="true"><Icon name="paw" size={22} /></span>}
            </button>
          );
        })}
      </div>
    </div>
  );
}
