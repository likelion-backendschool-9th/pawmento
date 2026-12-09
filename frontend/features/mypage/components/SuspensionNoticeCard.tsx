import Link from "next/link";
import { LEGAL_CONTACT_EMAIL } from "@/features/legal/legalDocument";
import type { AccountSuspension } from "@/features/member/types/account";
import { suspensionNotice } from "../utils/suspensionNotice";
import s from "./MoreScreen.module.css";

// 이용 정지 중인 회원에게 사유·끝나는 시각·막히는 기능과 이의 신청 경로를 보인다 (#1017-R7).
// 떠 있는 배너가 아니라 더보기 화면 안의 카드다 (#1017-R6)
export function SuspensionNoticeCard({ suspension }: { suspension: AccountSuspension | undefined }) {
  const notice = suspensionNotice(suspension);
  if (!notice) return null;
  return (
    <section className={s.suspension} aria-labelledby="more-suspension">
      <h2 id="more-suspension">이용 제한 중</h2>
      <p>{notice.endsAt}까지 {notice.blocked}를 할 수 없어요.</p>
      <dl>
        <div><dt>사유</dt><dd>{notice.reason}</dd></div>
        <div><dt>끝나는 시각</dt><dd>{notice.endsAt}</dd></div>
        <div><dt>계속 쓸 수 있는 것</dt><dd>{notice.allowed}</dd></div>
      </dl>
      <p>
        이의가 있으면 <Link href="/inquiry">문의하기로 이의 신청</Link>하거나 문의 이메일(
        <a href={`mailto:${LEGAL_CONTACT_EMAIL}`}>{LEGAL_CONTACT_EMAIL}</a>)로 알려 주세요.
      </p>
    </section>
  );
}
