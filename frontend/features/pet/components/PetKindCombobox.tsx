"use client";

import { useEffect, useId, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { serverPetSpeciesName, type PetKindChoice } from "../types/petSpecies";
import { isPetKindCompositionCommit, type PetKindField } from "../utils/petKindInput";
import { petKindOptions } from "../utils/petKindSearch";
import s from "./PetKindCombobox.module.css";

export function PetKindCombobox({ value, onChange, onPendingChange, legacyLabel }: PetKindField & { legacyLabel?: string }) {
  const currentLabel = value ? legacyLabel || serverPetSpeciesName(value) : "";
  const [draft, setDraft] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const id = useId();
  const listId = useId();
  const input = useRef<HTMLInputElement>(null);
  const popup = useRef<HTMLDivElement>(null);
  const composing = useRef(false);
  const compositionEndedAt = useRef<number | null>(null);
  const ignoreBlurInput = useRef(false);
  const { options, noMatch } = petKindOptions(draft ?? "");

  useEffect(() => {
    const list = popup.current;
    const option = list?.querySelectorAll<HTMLElement>('[role="option"]')[active];
    if (!open || !list || !option) return;
    if (option.offsetTop < list.scrollTop) list.scrollTop = option.offsetTop;
    else if (option.offsetTop + option.offsetHeight > list.scrollTop + list.clientHeight) {
      list.scrollTop = option.offsetTop + option.offsetHeight - list.clientHeight;
    }
  }, [active, open, draft]);

  function setPending(pending: boolean) {
    input.current?.setCustomValidity(pending ? "동물 종류를 선택하거나 입력한 이름을 확정해 주세요." : "");
    onPendingChange(pending);
  }

  function changeQuery(next: string) {
    setDraft(next === currentLabel && value ? null : next);
    setOpen(true);
    setActive(0);
    setPending(composing.current || !value || next !== currentLabel);
  }

  function choose(option: PetKindChoice) {
    const wasComposing = composing.current;
    if (wasComposing) {
      // 한글 조합 중에도 터치한 후보를 확정한다.
      ignoreBlurInput.current = true;
      composing.current = false;
      input.current?.blur();
    } else {
      input.current?.focus();
    }
    setDraft(null);
    setPending(false);
    onChange(option);
    setOpen(false);
  }

  const listActive = open && options[active] ? `${listId}-${options[active].species}` : undefined;
  return <div className={s.field} onBlur={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false); }}>
    <label htmlFor={id}>어떤 친구인가요?</label>
    <div className={s.control}>
      <input
        ref={input} id={id} role="combobox" aria-expanded={open} aria-controls={open ? listId : undefined}
        aria-autocomplete="list" aria-activedescendant={listActive} value={draft ?? currentLabel}
        placeholder="강아지, 고양이, 토끼…" autoComplete="off" required
        onClick={() => setOpen(true)}
        onFocus={() => { ignoreBlurInput.current = false; setOpen(true); setActive(0); }}
        onChange={(event) => { if (!ignoreBlurInput.current) changeQuery(event.target.value); }}
        onCompositionStart={() => { composing.current = true; setPending(true); }}
        onCompositionEnd={(event) => {
          composing.current = false;
          compositionEndedAt.current = event.timeStamp;
          if (!ignoreBlurInput.current) changeQuery(event.currentTarget.value);
        }}
        onKeyDown={(event) => {
          if (composing.current || event.nativeEvent.isComposing || event.keyCode === 229) return;
          if (isPetKindCompositionCommit(event.key, event.timeStamp, compositionEndedAt.current)) {
            event.preventDefault();
            return;
          }
          if (event.key === "ArrowDown" || event.key === "ArrowUp") {
            event.preventDefault();
            setOpen(true);
            const delta = event.key === "ArrowDown" ? 1 : -1;
            setActive((index) => open ? Math.max(0, Math.min(options.length - 1, index + delta)) : 0);
          } else if (event.key === "Enter" && open && options[active]) {
            event.preventDefault();
            choose(options[active]);
          } else if (event.key === "Escape" && open) {
            event.preventDefault();
            event.stopPropagation();
            setOpen(false);
          }
        }}
      />
      <button type="button" aria-label="동물 종류 목록" aria-expanded={open}
        onPointerDown={(event) => event.preventDefault()}
        onClick={() => { input.current?.focus(); setOpen(!open); setActive(0); }}>
        <Icon name="chevron" size={17} />
      </button>
    </div>
    {open && <div ref={popup} className={s.popup}>
      <ul id={listId} role="listbox" aria-label="동물 종류 추천">
        {options.map((option, index) => {
          const selected = value?.species === option.species && value.customSpeciesName === option.customSpeciesName;
          return <li key={option.species}>
            <button type="button" id={`${listId}-${option.species}`} role="option" aria-selected={selected}
              tabIndex={-1} data-active={index === active}
              onPointerDown={(event) => event.preventDefault()} onClick={() => choose(option)}>
              <span>{option.species === "CUSTOM" ? `‘${option.label}’ 직접 입력` : option.label}</span>
              {selected && <Icon name="check" size={16} />}
            </button>
          </li>;
        })}
      </ul>
      {noMatch && <p role="status">{options.length
        ? "목록에 없는 종류는 입력한 이름으로 등록할 수 있어요. 기본 후보에는 새·물고기·도마뱀 등이 있어요."
        : "동물 종류는 한 줄로 1~100자까지 입력해 주세요."}</p>}
    </div>}
  </div>;
}
