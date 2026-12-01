"use client";
import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Icon } from "@/components/Icon";
import { today, formatDate } from "@/lib/date";
import { calendarMonth, isCalendarDate, shiftCalendarMonth, swipeMonthDirection } from "@/lib/calendar";
import s from "./BirthdayDateField.module.css";
import { validBirthSelection, birthSelectionLabel } from "../utils/birthDateSelection";

export function BirthdayDateField({ value, onChange, allowPartial = false, describedBy }: {
  value: string; onChange: (value: string) => void; allowPartial?: boolean; describedBy?: string;
}) {
  const [open, setOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const selectionId = useId();
  const descriptionIds = describedBy ? selectionId + " " + describedBy : selectionId;
  function close() { setOpen(false); requestAnimationFrame(() => trigger.current?.focus()); }
  return <>
    <button ref={trigger} className={s.trigger} type="button" aria-label={allowPartial ? "출생 정보 선택" : "생일 날짜 선택"} aria-haspopup="dialog" aria-describedby={descriptionIds} onClick={() => setOpen(true)}><Icon name="calendar" size={19} /><span id={selectionId}>{allowPartial ? birthSelectionLabel(value) : isCalendarDate(value) ? formatDate(value, { year: "numeric", month: "long", day: "numeric" }) : "생일을 선택해 주세요"}</span><Icon name="chevron" size={16} /></button>
    {open && <BirthdayDialog value={value} allowPartial={allowPartial} onClose={close} onConfirm={(next) => { onChange(next); close(); }} />}
  </>;
}

function BirthdayDialog({ value, onClose, onConfirm, allowPartial }: { value: string; allowPartial: boolean; onClose: () => void; onConfirm: (value: string) => void }) {
  const max = today();
  const valid = allowPartial ? validBirthSelection(value, max) : isCalendarDate(value) && value <= max;
  const [selected, setSelected] = useState(valid ? value : "");
  const [month, setMonth] = useState(valid ? (value.length === 4 ? `${value}-01` : value.slice(0, 7)) : max.slice(0, 7));
  const { year, month: monthNumber, first, days } = calendarMonth(month);
  const maxYear = Number(max.slice(0, 4));
  const minYear = Math.min(year, allowPartial ? 1900 : maxYear - 150);
  const [picker, setPicker] = useState<"year" | "month" | null>(allowPartial && !valid ? "year" : allowPartial && value.length === 4 ? "month" : null);
  const choosingYear = picker === "year";
  const canChooseDay = !allowPartial || selected.length >= 7;
  const years = useRef<HTMLDivElement>(null);
  const selectedYear = useRef<HTMLButtonElement>(null);
  const yearToggle = useRef<HTMLButtonElement>(null);
  const yearListId = useId();
  const monthListId = useId();
  const monthToggle = useRef<HTMLButtonElement>(null);
  const selectedMonth = useRef<HTMLButtonElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const gesture = useRef<{ x: number; y: number } | null>(null);
  const ignoreClick = useRef(false);
  useEffect(() => {
    const previous = document.body.style.overflow;
    const element = dialog.current;
    document.body.style.overflow = "hidden"; element?.showModal();
    return () => { document.body.style.overflow = previous; element?.close(); };
  }, []);
  useEffect(() => {
    if (!choosingYear || !years.current || !selectedYear.current) return;
    const list = years.current;
    const button = selectedYear.current;
    list.scrollTop = button.offsetTop - list.offsetTop - (list.clientHeight - button.offsetHeight) / 2;
    button.focus({ preventScroll: true });
  }, [choosingYear]);
  useEffect(() => { if (picker === "month") selectedMonth.current?.focus({ preventScroll: true }); }, [picker]);
  function closePicker() {
    const trigger = picker === "month" ? monthToggle : yearToggle;
    setPicker(null); requestAnimationFrame(() => trigger.current?.focus());
  }
  function pickerKey(event: React.KeyboardEvent<HTMLButtonElement>, columns: number) {
    const buttons = Array.from(event.currentTarget.parentElement?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? []);
    const index = buttons.indexOf(event.currentTarget);
    const delta = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -columns, ArrowDown: columns }[event.key];
    if (delta) { event.preventDefault(); buttons[Math.max(0, Math.min(buttons.length - 1, index + delta))]?.focus(); }
    else if (event.key === "Home" || event.key === "End") { event.preventDefault(); buttons[event.key === "Home" ? 0 : buttons.length - 1]?.focus(); }
    else if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); closePicker(); }
  }
  function move(delta: number) { setMonth((current) => { const next = shiftCalendarMonth(current, delta); return next > max.slice(0, 7) ? max.slice(0, 7) : next; }); }
  return createPortal(<dialog ref={dialog} className={s.dialog} aria-label={allowPartial ? "출생 정보 선택" : "생일 선택"} onCancel={(event) => { event.preventDefault(); if (picker) closePicker(); else onClose(); }} onClick={(event) => {
    if (event.target !== event.currentTarget) return;
    const rect = event.currentTarget.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) onClose();
  }}>
    <header className={s.header}><h2>{choosingYear ? "태어난 연도를 골라주세요" : picker === "month" ? "태어난 달을 골라주세요" : "언제 태어났나요?"}</h2></header>
    <div className={s.month}>
      <div className={s.monthLabel} data-partial={allowPartial}>
        <button ref={yearToggle} type="button" className={s.periodToggle} aria-label="태어난 연도 선택" aria-haspopup="listbox" aria-expanded={choosingYear} aria-controls={yearListId} onClick={() => setPicker(choosingYear ? null : "year")}>{allowPartial ? selected ? `${Number(selected.slice(0, 4))}년` : "연도" : `${year}년`}<Icon name="chevron" size={13} /></button>
        <button ref={monthToggle} type="button" disabled={allowPartial && !selected} className={s.periodToggle} aria-label="태어난 월 선택" aria-haspopup="listbox" aria-expanded={picker === "month"} aria-controls={monthListId} onClick={() => setPicker(picker === "month" ? null : "month")}>{allowPartial ? selected.length >= 7 ? `${Number(selected.slice(5, 7))}월` : "월" : `${monthNumber}월`}<Icon name="chevron" size={13} /></button>
        {allowPartial && <button type="button" className={s.periodToggle} aria-label="태어난 일 선택" disabled={selected.length < 7} aria-pressed={!picker} onClick={() => setPicker(null)}>{selected.length === 10 ? `${Number(selected.slice(8, 10))}일` : "일"}<Icon name="chevron" size={13} /></button>}
      </div>
    </div>
    {allowPartial && <p className={s.partialHint}>연도만, 연·월까지도 괜찮아요.</p>}
    {allowPartial && !picker && canChooseDay && <p className={s.calendarCaption}>{year}년 {monthNumber}월</p>}
    {choosingYear ? <div ref={years} id={yearListId} className={s.years} role="listbox" aria-label="태어난 연도">
      {Array.from({ length: maxYear - Math.max(1, minYear) + 1 }, (_, index) => { const option = maxYear - index; return <button ref={option === year ? selectedYear : undefined} key={option} type="button" role="option" disabled={allowPartial && option < 1900} aria-selected={allowPartial ? Boolean(selected) && Number(selected.slice(0, 4)) === option : option === year} tabIndex={option === year ? 0 : -1} onKeyDown={(event) => pickerKey(event, 3)} onClick={() => { const next = `${String(option).padStart(4, "0")}-${String(monthNumber).padStart(2, "0")}`; setMonth(next > max.slice(0, 7) ? max.slice(0, 7) : next); if (allowPartial) { setSelected(String(option).padStart(4, "0")); setPicker("month"); } else closePicker(); }}>{option}<span>년</span></button>; })}
    </div> : picker === "month" ? <div id={monthListId} className={s.months} role="listbox" aria-label="태어난 월">
      {Array.from({ length: 12 }, (_, index) => { const option = index + 1; return <button key={option} ref={option === monthNumber ? selectedMonth : undefined} type="button" role="option" aria-selected={allowPartial ? selected.length >= 7 && Number(selected.slice(5, 7)) === option : option === monthNumber} disabled={year === maxYear && option > Number(max.slice(5, 7))} tabIndex={option === monthNumber ? 0 : -1} onKeyDown={(event) => pickerKey(event, 4)} onClick={() => { const next = `${String(year).padStart(4, "0")}-${String(option).padStart(2, "0")}`; setMonth(next); if (allowPartial) setSelected(next); closePicker(); }}>{option}월</button>; })}
    </div> : canChooseDay ? <div className={s.swipe} onPointerDown={(event) => { if (event.isPrimary && event.button === 0) { gesture.current = { x: event.clientX, y: event.clientY }; ignoreClick.current = false; } }} onPointerMove={(event) => { const start = gesture.current; if (start && Math.abs(event.clientX - start.x) > 12 && Math.abs(event.clientX - start.x) > Math.abs(event.clientY - start.y) * 1.25) event.currentTarget.setPointerCapture(event.pointerId); }} onPointerUp={(event) => { const start = gesture.current; gesture.current = null; if (!start) return; const direction = swipeMonthDirection(event.clientX - start.x, event.clientY - start.y); if (direction) { ignoreClick.current = true; requestAnimationFrame(() => { ignoreClick.current = false; }); move(direction); } }} onPointerCancel={() => { gesture.current = null; }} onClickCapture={(event) => { if (ignoreClick.current) { event.preventDefault(); event.stopPropagation(); ignoreClick.current = false; } }}>
      <div className={s.week} aria-hidden="true">{["일", "월", "화", "수", "목", "금", "토"].map((day) => <span key={day}>{day}</span>)}</div>
      <div className={s.days} role="group" aria-label={`${year}년 ${monthNumber}월 날짜`}>
        {Array.from({ length: first }, (_, index) => <span key={`blank-${index}`} />)}
        {Array.from({ length: days }, (_, index) => { const day = `${month}-${String(index + 1).padStart(2, "0")}`; return <button key={day} type="button" disabled={day > max} aria-label={day} aria-pressed={selected === day} onClick={() => setSelected(day)}>{index + 1}</button>; })}
      </div>
    </div> : <p className={s.calendarCaption}>연도와 월을 먼저 선택해 주세요.</p>}
    {(allowPartial || !picker) && <button type="button" className={s.confirm} disabled={!selected} onClick={() => onConfirm(selected)}>{allowPartial && selected.length !== 10 ? selected ? `${birthSelectionLabel(selected)}으로 선택` : "이 정보로 선택" : "이 날짜로 선택"}</button>}
  </dialog>, document.body);
}
