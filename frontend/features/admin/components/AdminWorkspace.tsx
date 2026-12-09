"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { AdminInquiryScreen } from "./AdminInquiryScreen";
import { AdminMemberScreen } from "./AdminMemberScreen";
import { AdminNoticeScreen } from "./AdminNoticeScreen";
import { AdminOverviewScreen } from "./AdminOverviewScreen";
import { AdminQuestionScreen } from "./AdminQuestionScreen";
import { AdminReportScreen } from "./AdminReportScreen";
import type { AdminReportListQuery } from "../types/adminReport";
import type { InquiryStatusFilter } from "../types/adminInquiry";
import type { QuestionListFilter } from "../types/adminQuestion";
import { toApiReportStatus, type ReportStatus } from "../utils/adminPreviewData";
import { inquirySearch } from "../utils/inquiryListState";
import { noticeSearch } from "../utils/noticeListState";
import { questionSearch } from "../utils/questionListState";
import { reportListSearch } from "../utils/reportListState";
import styles from "./AdminWorkspace.module.css";

const sections = [
  { id: "overview", label: "운영 현황", icon: "grid", group: "운영" },
  { id: "reports", label: "신고 관리", icon: "shield", group: "운영" },
  { id: "members", label: "회원 조회", icon: "users", group: "운영" },
  { id: "questions", label: "질문 관리", icon: "question", group: "운영" },
  { id: "inquiries", label: "문의 관리", icon: "mail", group: "운영" },
  { id: "notices", label: "공지 관리", icon: "edit", group: "운영" },
  { id: "activity", label: "유입·활성", icon: "chart", group: "분석" },
  { id: "errors", label: "서비스 오류", icon: "alert", group: "분석" },
  { id: "ai-postcards", label: "AI·엽서", icon: "mail", group: "분석" },
] as const;

export type AdminSection = typeof sections[number]["id"];

export function previewHref(section: AdminSection) {
  return section === "overview" ? "/admin-preview" : `/admin-preview?view=${section}`;
}

export function previewReportHref({ status = "PENDING", cursor = null, reportId }: Partial<AdminReportListQuery> & { reportId?: string } = {}) {
  const query = reportListSearch({ status, cursor });
  if (reportId) query.set("report", reportId);
  return `${previewHref("reports")}&${query}`;
}

// 상태 없이 상세를 열면 처리 완료 신고가 대기 목록 옆에 열리므로 신고의 상태를 함께 넘긴다 (#666 화면과 데이터 흐름)
export function previewReportDetailHref({ id, status }: { id: string; status: ReportStatus }) {
  return previewReportHref({ status: toApiReportStatus(status), reportId: id });
}

export function previewQuestionHref({ filter, page, questionId }: {
  filter?: QuestionListFilter;
  page?: number;
  questionId?: number | "new";
} = {}) {
  const suffix = questionSearch({ filter, page, questionId }).toString();
  return previewHref("questions") + (suffix ? `&${suffix}` : "");
}

export function previewInquiryHref(target: { status?: InquiryStatusFilter; page?: number; inquiryId?: number } = {}) {
  const suffix = inquirySearch(target).toString();
  return previewHref("inquiries") + (suffix ? `&${suffix}` : "");
}

export function previewNoticeHref(target: { page?: number; noticeId?: number } = {}) {
  const suffix = noticeSearch(target).toString();
  return previewHref("notices") + (suffix ? `&${suffix}` : "");
}

export function previewSection(value: string | null) {
  return sections.find(({ id }) => id === value)?.id ?? "overview";
}

export function PreviewPagination({ page, pageCount, label, onChange }: {
  page: number;
  pageCount: number;
  label: string;
  onChange: (page: number) => void;
}) {
  if (pageCount <= 1) return null;
  return <nav className={styles.pagination} aria-label={label}>
    <button type="button" className={styles.control} disabled={page === 1} onClick={() => onChange(page - 1)}>이전 페이지</button>
    <span role="status">{page} / {pageCount} 페이지</span>
    <button type="button" className={styles.control} disabled={page === pageCount} onClick={() => onChange(page + 1)}>다음 페이지</button>
  </nav>;
}

const realSections: Partial<Record<string, AdminSection>> = {
  "/admin": "overview", "/admin/reports": "reports", "/admin/members": "members", "/admin/questions": "questions",
  "/admin/inquiries": "inquiries", "/admin/notices": "notices",
};
const realSectionIds = new Set(Object.values(realSections));

function realHref(section: AdminSection) {
  return section === "overview" ? "/admin"
    : Object.entries(realSections).find(([, id]) => id === section)?.[0] ?? "/admin";
}

type WorkspaceProps =
  | { pathname: string; allowed?: boolean; onSignOut?: () => void; preview?: false }
  | { preview: true; section: AdminSection; children: ReactNode; actions: ReactNode };

export function AdminWorkspace(props: WorkspaceProps) {
  // 실제 화면은 서버와 연결된 운영 현황·신고 관리·회원 조회·질문 관리·문의 관리·공지 관리만 메뉴에 보인다 (#666-R1, #665-R2, #750-R3, #956-R3, #1065-R6)
  const visible = props.preview ? sections : sections.filter(({ id }) => realSectionIds.has(id));
  const realSection = props.preview ? undefined : realSections[props.pathname.replace(/\/$/, "")];
  const current = visible.find(({ id }) => id === (props.preview ? props.section : realSection));
  const href = props.preview ? previewHref : realHref;
  const denied = !props.preview && props.allowed === false;
  const unavailable = !props.preview && !realSection;
  const title = denied ? "관리자 권한이 필요해요" : unavailable ? "아직 연결되지 않은 화면이에요" : current?.label;
  const router = useRouter();
  // 신고 상세의 ‘회원 보기’가 회원 조회로 넘길 회원 ID. 주소에 두지 않고 회원 조회가 열릴 때 한 번 넘기고 비운다.
  // 로그아웃·계정 전환 때는 이 화면이 세션마다 새로 그려져 함께 비워진다 (#745-R5)
  const [memberHandoff, setMemberHandoff] = useState<string | null>(null);

  if (denied) {
    return <main id="main" className={styles.access}>
      <h1>{title}</h1>
      <p>관리자 계정만 운영 화면을 열 수 있어요.</p>
      <Link className="button primary" href="/home">홈으로 돌아가기</Link>
    </main>;
  }

  return <div className={styles.workspace}>
    <aside className={styles.sidebar}>
      <Link href={href("overview")} className={styles.brand} aria-label="PawMento 운영 현황">
        <Image src="/images/4abce15e-8aa3-43d2-97ca-0b3435fecf61.png" alt="" width={38} height={38} unoptimized />
        <span>PawMento<small>관리자</small></span>
      </Link>
      <nav aria-label="관리자 메뉴">
        {(["운영", "분석"] as const).map((group) => {
          const items = visible.filter((entry) => entry.group === group);
          if (!items.length) return null;
          return <div className={styles.navGroup} key={group}>
            <p>{group}</p>
            {items.map(({ id, label, icon }) => <Link key={id} href={href(id)}
              aria-label={label} aria-current={!unavailable && current?.id === id ? "page" : undefined}>
              <Icon name={icon} size={18} /><span>{label}</span>
            </Link>)}
          </div>;
        })}
      </nav>
      {/* 실제 관리자 화면에서만 일반 회원과 같은 홈으로 간다. 업무 메뉴와 나눠 사이드바 맨 아래에 둔다 (#824-R1) */}
      {!props.preview && <div className={styles.sidebarFooter}>
        <Link href="/home" aria-label="홈으로"><Icon name="home" size={18} /><span>홈으로</span></Link>
      </div>}
    </aside>
    <div className={styles.body}>
      <header className={styles.top}>
        <div className={styles.breadcrumb}><span>관리자</span><Icon name="chevron" size={14} /><strong>{unavailable ? "미연동" : title}</strong></div>
        <div className={styles.topActions}>
          {props.preview && <><span className={styles.sample}>예시 데이터</span>{props.actions}</>}
          <span className={styles.identity}><Icon name="user" size={17} /> 관리자</span>
          {!props.preview && props.onSignOut && (
            <button className={styles.control} type="button" onClick={props.onSignOut}>로그아웃</button>
          )}
        </div>
      </header>
      <main className={styles.main} id="main">
        <div className={styles.heading}>
          <h1>{title}</h1>
        </div>
        {props.preview ? props.children : realSection === "reports" ? <AdminReportScreen onOpenMember={(memberId) => {
          setMemberHandoff(memberId);
          router.push(realHref("members"));
        }} />
          : realSection === "members" ? <AdminMemberScreen handoff={memberHandoff} onTake={() => setMemberHandoff(null)} />
          : realSection === "questions" ? <AdminQuestionScreen />
          : realSection === "inquiries" ? <AdminInquiryScreen onOpenMember={(memberId) => {
            setMemberHandoff(memberId);
            router.push(realHref("members"));
          }} />
          : realSection === "notices" ? <AdminNoticeScreen />
          : realSection === "overview" ? <AdminOverviewScreen />
          : <section className={styles.panel}>
            <p>업무 화면이 연결되면 관리자 메뉴에서 열 수 있어요.</p>
            <Link className="button primary" href="/admin">운영 현황으로</Link>
          </section>}
      </main>
    </div>
  </div>;
}
