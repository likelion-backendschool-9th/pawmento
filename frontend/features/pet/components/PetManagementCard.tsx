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
    <CollectionHeading title="반려동물 관리" label="PET MANAGEMENT">
      <RecordActionLink href="/pets/new" icon="plus">반려동물 등록</RecordActionLink>
    </CollectionHeading>
    {familyJoin && <Link href="/family/join" className={s.join}>초대 코드로 참여<Icon name="chevron" size={14} /></Link>}
  </div>;
}

export function PetManagementCard({ name, photo, role, birth, profileHref, children, managementActions }: {
  name: string; photo?: string | null;
  birth: ReactNode; children: ReactNode; managementActions?: ReactNode;
} & ({ role: "OWNER"; profileHref: string } | { role: "FAMILY"; profileHref?: never })) {
  const roleLabel = role === "OWNER" ? "보호자" : "가족";
  const profile = <>
    <Photo src={photo || undefined} alt={`${name} 프로필`} className={s.portrait} />
    <div className={s.info}>
      <h2>{name}</h2>
      <span className={s.role}>{roleLabel}</span>
      <div className={s.birth}><Icon name="calendar" size={14} />{birth}</div>
    </div>
  </>;
  return <article className={s.card} aria-label={`${name} · ${roleLabel}`}>
    {role === "OWNER" ? (
      <Link href={profileHref} className={s.profile} aria-label={`${name} 프로필 수정`}>
        {profile}
        <Icon name="chevron" size={18} />
      </Link>
    ) : (
      <div className={s.profile}>{profile}</div>
    )}
    <div className={s.select}>{children}</div>
    {managementActions && <div className={s.managementActions}>{managementActions}</div>}
  </article>;
}
