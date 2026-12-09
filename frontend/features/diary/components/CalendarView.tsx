"use client";
import Image from "next/image";
import { useId, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { today, formatDate } from "@/lib/date";
import { calendarMonth, calendarMonthFromYear, shiftCalendarMonth, swipeMonthDirection } from "../utils/calendarMonth";
import calendarStyles from "./Calendar.module.css";

const weekdays = ["일", "월", "화", "수", "목", "금", "토"];
const months = Array.from({ length: 12 }, (_, index) => index + 1);

function MonthPicker({ month, latestMonth, onChange }: {
  month: string;
  latestMonth: string;
  onChange: (month: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const { year, month: shownMonth } = calendarMonth(month);
  const [yearInput, setYearInput] = useState(String(year));
  const pickedYear = Number(yearInput);
  const latestYear = Number(latestMonth.slice(0, 4));
  const validYear = calendarMonthFromYear(yearInput, 1) !== null && pickedYear <= latestYear;

  return (
    <>
      <button type="button" className={calendarStyles.monthButton} aria-haspopup="dialog"
        aria-label={`${year}년 ${shownMonth}월, 보고 있는 연월 선택`}
        onClick={() => {
          setYearInput(String(year));
          dialog.current?.showModal();
        }}>
        <span className={calendarStyles.monthTitle} aria-live="polite">
          <span className={calendarStyles.monthYear}>{year}년</span>{" "}
          <span className={calendarStyles.monthName}>{shownMonth}<span>월</span></span>
        </span>
        <span className={calendarStyles.monthChevron} aria-hidden="true"><Icon name="down" size={14} /></span>
      </button>
      <dialog ref={dialog} className={calendarStyles.monthDialog} aria-labelledby={titleId}>
        <header className={calendarStyles.dialogHeading}>
          <h2 id={titleId}>보고 싶은 달 선택</h2>
          <button type="button" className={calendarStyles.monthControl} aria-label="월 선택 닫기"
            onClick={() => dialog.current?.close()}><Icon name="close" size={18} /></button>
        </header>
        <div className={calendarStyles.yearRow}>
          <button type="button" className={`${calendarStyles.monthControl} ${calendarStyles.previous}`} aria-label="이전 해"
            disabled={!validYear || pickedYear === 1} onClick={() => setYearInput(String(pickedYear - 1))}>
            <Icon name="chevron" size={17} />
          </button>
          <label className={calendarStyles.yearField}>
            <input aria-label="연도" inputMode="numeric" maxLength={4} value={yearInput}
              aria-invalid={!validYear} onChange={event => setYearInput(event.target.value)} />
            년
          </label>
          <button type="button" className={calendarStyles.monthControl} aria-label="다음 해"
            disabled={!validYear || pickedYear === latestYear} onClick={() => setYearInput(String(pickedYear + 1))}>
            <Icon name="chevron" size={17} />
          </button>
        </div>
        <div className={calendarStyles.monthOptions} role="group" aria-label="월">
          {months.map(value => {
            const next = calendarMonthFromYear(yearInput, value);
            return (
              <button key={value} type="button" disabled={!next || next > latestMonth}
                aria-pressed={next === month}
                onClick={() => {
                  if (!next || next > latestMonth) return;
                  onChange(next);
                  dialog.current?.close();
                }}>
                {value}월
              </button>
            );
          })}
        </div>
      </dialog>
    </>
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
  const latestMonth = current.slice(0, 7);
  const [localMonth, setLocalMonth] = useState((selected ?? current).slice(0, 7));
  const month = shownMonth ?? localMonth;
  function setMonth(value: React.SetStateAction<string>) {
    const next = typeof value === "function" ? value(month) : value;
    if (next > latestMonth || next === month) return;
    if (onMonthChange) onMonthChange(next); else setLocalMonth(next);
  }
  const { first, days } = calendarMonth(month);
  const trailing = (7 - (first + days) % 7) % 7;
  const gesture = useRef<{ id: number; x: number; y: number } | null>(null);
  const dragged = useRef(false);
  function shift(delta: number) {
    setMonth(value => shiftCalendarMonth(value, delta));
  }
  return (
    <div className={calendarStyles.calendar}>
      <div className={calendarStyles.header}>
        <span className={calendarStyles.monthArt} aria-hidden="true">
          <Image src="/images/postcards/demo-park.png" alt="" fill sizes="(max-width: 480px) 66vw, 300px" />
        </span>
        <span className={calendarStyles.pawTrail} aria-hidden="true">
          <Icon name="paw" size={15} />
          <Icon name="paw" size={18} />
        </span>
        <MonthPicker month={month} latestMonth={latestMonth} onChange={setMonth} />
        <button type="button" className={calendarStyles.todayButton}
          aria-pressed={selected === current && month === current.slice(0, 7)}
          onClick={() => {
            if (onToday) { onToday(); return; }
            setMonth(current.slice(0, 7));
            if (selected !== current) onSelect?.(current);
          }} aria-label="오늘 날짜로 이동">오늘</button>
      </div>
      <div className={calendarStyles.grid} tabIndex={0} role="group" aria-label="달력 날짜 · 좌우로 넘겨 월 이동"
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

        {weekdays.map((day, index) => (
          <span className={calendarStyles.weekday} data-weekday={index} key={day}>
            {day}
          </span>
        ))}
        {Array.from({ length: first }, (_, i) => (
          <span className={calendarStyles.blank} key={`before-${i}`} aria-hidden="true" />
        ))}
        {Array.from({ length: days }, (_, i) => {
          const day = String(i + 1).padStart(2, "0");
          const date = `${month}-${day}`;
          const count = counts?.[date] ?? 0;
          const future = date > current;
          return (
            <button
              type="button"
              className={calendarStyles.day}
              data-weekday={(first + i) % 7}
              key={date}
              disabled={future}
              onClick={() => onSelect?.(date)}
              aria-label={`${formatDate(date)} ${future ? "선택할 수 없는 미래 날짜" : counts ? `기록 ${count}개` : "기록 건수 확인 중"}`}
              aria-pressed={date === selected}
              aria-current={date === current ? "date" : undefined}
            >
              <span>{i + 1}</span>
              {count > 0 && <span className={calendarStyles.mark} aria-hidden="true"><Icon name="paw" size={15} /></span>}
            </button>
          );
        })}
        {Array.from({ length: trailing }, (_, i) => (
          <span className={calendarStyles.blank} key={`after-${i}`} aria-hidden="true" />
        ))}
      </div>
    </div>
  );
}
