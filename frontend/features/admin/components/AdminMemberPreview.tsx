import Link from "next/link";
import { useMemo, useState } from "react";
import { createPreviewMemberSource, type PreviewMemberRow } from "../api/adminMemberSource";
import { getPreviewMemberHistoryPage, type PreviewMemberHistoryItem, type PreviewReport } from "../utils/adminPreviewData";
import { AdminMemberLookup } from "./AdminMemberLookup";
import { PreviewPagination, previewReportDetailHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

// 데모 회원 조회. 실제 화면과 같은 검색 화면에 예시 출처를 넘기고, 소유 수와 신고 이력을 덧붙인다 (#794, #665-R2)
export function AdminMemberPreview({ reports }: { reports: PreviewReport[] }) {
  const source = useMemo(() => createPreviewMemberSource(), []);
  return <AdminMemberLookup source={source} placeholder="예시-101 또는 예시회원#0101">
    {(member) => <PreviewMemberExtras key={member.memberId} member={member} reports={reports} />}
  </AdminMemberLookup>;
}

function PreviewMemberExtras({ member, reports }: { member: PreviewMemberRow; reports: PreviewReport[] }) {
  const [page, setPage] = useState(1);
  return <>
    <dl className={styles.detailList}>
      <div><dt>직접 소유한 반려동물</dt><dd>{member.ownedPetCount}마리</dd></div>
    </dl>
    <MemberReportHistory {...getPreviewMemberHistoryPage(member.preview, reports, page)} onPageChange={setPage} />
  </>;
}

function MemberReportHistory({ items, page, pageCount, onPageChange }: {
  items: PreviewMemberHistoryItem[];
  page: number;
  pageCount: number;
  onPageChange: (page: number) => void;
}) {

  return <>
    <h3 id="admin-member-report-history">관련 신고와 조치</h3>
    {items.length === 0
      ? <p className={styles.muted}>이 회원과 관련된 신고가 없어요.</p>
      : <div className={styles.tableWrap}>
        <table aria-labelledby="admin-member-report-history">
          <thead><tr>{["신고 ID", "회원 관계", "접수 시각", "상태", "조치 이력"].map((label) =>
            <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{items.map((report) => <tr key={report.id}>
            <th scope="row"><Link href={previewReportDetailHref(report)} scroll={false}>{report.id}</Link></th>
            <td>{report.role}</td>
            <td>{report.received}</td>
            <td><span className={styles.badge} data-pending={report.status === "대기" || undefined}>{report.status}</span></td>
            <td>{report.memo ?? "—"}</td>
          </tr>)}</tbody>
        </table>
      </div>}
    <PreviewPagination page={page} pageCount={pageCount} label="관련 신고 이력 페이지" onChange={onPageChange} />
  </>;
}
