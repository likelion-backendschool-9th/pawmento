import Link from "next/link";
import { useState } from "react";
import { getPreviewMemberHistoryPage, lookupPreviewMember, type PreviewReport } from "../utils/adminPreviewData";
import { previewReportHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

export function AdminMemberPreview({ reports, query, onSearch }: {
  reports: PreviewReport[];
  query: string | null;
  onSearch: (query: string) => void;
}) {
  const [page, setPage] = useState(1);
  const result = query === null ? null : lookupPreviewMember(query);
  const invalid = result?.status === "invalid";

  return <section className={styles.panel} aria-labelledby="admin-member-lookup">
    <h2 id="admin-member-lookup">회원 기본 조회</h2>
    <form className={styles.filters} onSubmit={(event) => {
      event.preventDefault();
      const input = new FormData(event.currentTarget).get("member");
      setPage(1);
      onSearch(String(input ?? "").trim());
    }}>
      <label className={styles.memberLookupField}>회원 ID 또는 닉네임#태그
        <input name="member" type="search" placeholder="예시-101 또는 예시회원#0101"
          defaultValue={query ?? ""} aria-invalid={invalid || undefined}
          aria-describedby={invalid ? "admin-member-input-error" : undefined} />
      </label>
      <button className="button primary" type="submit">검색</button>
    </form>
    {invalid && <p className="error" id="admin-member-input-error" role="alert">
      회원 ID 또는 닉네임#태그를 입력해 주세요. 태그는 숫자 4자리예요.
    </p>}
    {result?.status === "missing" && <p role="status">일치하는 회원을 찾을 수 없어요.</p>}
    {result?.status === "found" && <>
      <p className="visually-hidden" role="status">{result.member.nickname}#{result.member.tag} 회원을 찾았어요.</p>
      <dl className={styles.detailList}>
        <div><dt>회원 ID</dt><dd>{result.member.id}</dd></div>
        <div><dt>닉네임#태그</dt><dd>{result.member.nickname}#{result.member.tag}</dd></div>
        <div><dt>가입 시각 (KST)</dt><dd>{result.member.joinedAt}</dd></div>
        <div><dt>계정 상태</dt><dd>{result.member.status}</dd></div>
        <div><dt>직접 소유한 반려동물</dt><dd>{result.ownedPetCount}마리</dd></div>
      </dl>
      <MemberReportHistory
        history={getPreviewMemberHistoryPage(result.member, reports, page)}
        onPageChange={setPage}
      />
    </>}
  </section>;
}

function MemberReportHistory({ history, onPageChange }: {
  history: ReturnType<typeof getPreviewMemberHistoryPage>;
  onPageChange: (page: number) => void;
}) {
  const { items, page, pageCount } = history;

  return <>
    <h3 id="admin-member-report-history">관련 신고와 조치</h3>
    {items.length === 0
      ? <p className={styles.muted}>이 회원과 관련된 신고가 없어요.</p>
      : <div className={styles.tableWrap}>
        <table aria-labelledby="admin-member-report-history">
          <thead><tr>{["신고 ID", "회원 관계", "접수 시각", "상태", "조치 이력"].map((label) =>
            <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{items.map((report) => <tr key={report.id}>
            <th scope="row"><Link href={previewReportHref({ reportId: report.id })} scroll={false}>{report.id}</Link></th>
            <td>{report.role}</td>
            <td>{report.received}</td>
            <td><span className={styles.badge} data-pending={report.status === "대기" || undefined}>{report.status}</span></td>
            <td>{report.memo ?? "—"}</td>
          </tr>)}</tbody>
        </table>
      </div>}
    {pageCount > 1 && <nav className={styles.reportPagination} aria-label="관련 신고 이력 페이지">
      <button type="button" className={styles.control} disabled={page === 1} onClick={() => onPageChange(page - 1)}>이전 페이지</button>
      <span role="status">{page} / {pageCount} 페이지</span>
      <button type="button" className={styles.control} disabled={page === pageCount} onClick={() => onPageChange(page + 1)}>다음 페이지</button>
    </nav>}
  </>;
}
