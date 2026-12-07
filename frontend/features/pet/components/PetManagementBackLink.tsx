import Link from "next/link";
import { Icon } from "@/components/Icon";
import s from "./PetManagementBackLink.module.css";

// 반려동물 관리 화면의 복귀 링크 모양을 하나로 맞춘다 (#836).
// 주소로 돌아가면 href, 미저장 확인처럼 돌아가기 전에 할 일이 있으면 onClick을 쓴다
export function PetManagementBackLink(props: { children: string } & (
  { href: string } | { onClick: () => void; disabled?: boolean }
)) {
  const content = <><span><Icon name="chevron" size={16} /></span>{props.children}</>;
  return <div className={s.row}>
    {"href" in props
      ? <Link href={props.href} className={s.link}>{content}</Link>
      : <button type="button" className={`${s.link} ${s.button}`} disabled={props.disabled} onClick={props.onClick}>{content}</button>}
  </div>;
}
