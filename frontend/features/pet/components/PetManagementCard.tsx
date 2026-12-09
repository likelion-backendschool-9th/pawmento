import Link from "next/link";
import { useId, useRef, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { CollectionHeading } from "@/components/CollectionHeading";
import { RecordActionButton, RecordActionLink } from "@/components/RecordAction";
import s from "./PetManagementList.module.css";

export function PetManagementHeading({ familyJoin = false }: { familyJoin?: boolean }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();

  return <div className={s.heading}>
    <CollectionHeading title="반려동물 관리" label="PET MANAGEMENT">
      {familyJoin ? (
        <RecordActionButton icon="plus" aria-haspopup="dialog" onClick={() => dialog.current?.showModal()}>
          반려동물 등록
        </RecordActionButton>
      ) : (
        <RecordActionLink href="/pets/new" icon="plus">반려동물 등록</RecordActionLink>
      )}
    </CollectionHeading>
    {familyJoin && (
      <dialog ref={dialog} className="dialog" aria-labelledby={titleId}>
        <h2 id={titleId}>어떻게 함께할까요?</h2>
        <div className={s.registrationChoices}>
          <Link href="/pets/new" className="button primary full" onNavigate={() => dialog.current?.close()}>
            <Icon name="plus" size={16} />새 반려동물 등록
          </Link>
          <Link href="/family/join" className="button secondary full" onNavigate={() => dialog.current?.close()}>
            초대 코드로 참여
          </Link>
          <button type="button" className="button secondary full" onClick={() => dialog.current?.close()}>
            취소
          </button>
        </div>
      </dialog>
    )}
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
      <div className={s.birth}><Icon name="cake" size={14} />{birth}</div>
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
