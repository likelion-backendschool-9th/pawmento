import Link from "next/link";
import type { ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionLink } from "@/components/RecordAction";
import { PetManagementBackLink } from "./PetManagementBackLink";
import s from "./PetManagementList.module.css";

export function PetManagementHeading({ familyJoin = false }: { familyJoin?: boolean }) {
  return <div className={s.heading}>
    <PetManagementBackLink href="/settings">설정</PetManagementBackLink>
    <CollectionHeading title="반려동물 관리" body="함께하는 아이들의 프로필과 가족을 관리해요.">
      <RecordActionLink href="/pets/new" icon="plus">반려동물 등록</RecordActionLink>
    </CollectionHeading>
    {familyJoin && <Link href="/family/join" className={s.join}>초대 코드로 참여<Icon name="chevron" size={14} /></Link>}
  </div>;
}

export function PetManagementCard({ name, photo, mode, role, birth, profileHref, children, managementActions }: {
  name: string; photo?: string | null; mode: "ACTIVE" | "GARDEN";
  role: "OWNER" | "FAMILY"; birth: ReactNode; profileHref: string; children: ReactNode; managementActions?: ReactNode;
}) {
  return <article className={s.card} aria-label={`${name} · ${role === "OWNER" ? "보호자" : "가족"}`}>
    <Link href={profileHref} className={s.profile} aria-label={`${name} ${role === "OWNER" ? "프로필 관리" : "가족 정보"}`}>
      <Photo src={photo || undefined} alt={`${name} 프로필`} className={s.portrait} />
      <div className={s.info}>
        <h2>{name}</h2>
        <div className={s.badges}>
          <span className={mode === "GARDEN" ? s.garden : s.active}>{mode === "GARDEN" ? "기억의 정원" : "함께하는 일상"}</span>
          <span className={s.role}>{role === "OWNER" ? "보호자" : "가족"}</span>
        </div>
        <div className={s.birth}><Icon name="calendar" size={14} />{birth}</div>
      </div>
      <Icon name="chevron" size={18} />
    </Link>
    <div className={s.select}>{children}</div>
    {managementActions && <div className={s.managementActions}>{managementActions}</div>}
  </article>;
}
