import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import s from "./PetStartChoices.module.css";

export function PetStartChoices({ registerHref, joinHref, onNavigate, children }: {
  registerHref: string;
  joinHref: string;
  onNavigate?: () => void;
  children?: ReactNode;
}) {
  return <div className={s.choices}>
    <Link className={s.choice} href={registerHref} onNavigate={onNavigate}>
      <span className={s.profilePreview} aria-hidden="true"><Photo src="reference:portrait" alt="" /><span><Icon name="paw" size={14} /></span></span>
      <span><strong>처음 기록해요</strong><span className={s.choiceAction}>아이 소개하기 <Icon name="arrow" size={14} /></span></span>
    </Link>
    <Link className={`${s.choice} ${s.inviteChoice}`} href={joinHref} onNavigate={onNavigate}>
      <span className={s.invitationPreview} aria-hidden="true"><span className={s.invitationPhoto}><Photo src="reference:running" alt="" /></span><span className={s.invitationMail}><Icon name="mail" size={33} /><Icon name="paw" size={12} /></span></span>
      <span><strong>초대받았어요</strong><span className={s.choiceAction}>초대 코드로 함께하기 <Icon name="arrow" size={14} /></span></span>
    </Link>
    {children}
  </div>;
}
