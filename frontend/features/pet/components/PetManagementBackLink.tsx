import Link from "next/link";
import { Icon } from "@/components/Icon";
import s from "./PetManagementBackLink.module.css";

export function PetManagementBackLink({ href, children }: { href: string; children: string }) {
  return <div className={s.row}>
    <Link href={href} className={s.link}><span><Icon name="chevron" size={16} /></span>{children}</Link>
  </div>;
}
