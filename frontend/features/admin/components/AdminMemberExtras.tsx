import Link from "next/link";
import { useEffect, useReducer, useRef } from "react";
import type { AdminMemberReportItem, AdminMemberReportSource, AdminMemberRow } from "../types/adminMember";
import {
  currentReportCursor, initialReportHistory, memberReportHistory, memberReportRelationLabels, reportHistoryFailure,
} from "../utils/memberReportHistoryState";
import { formatReportTime, reportStatusLabels } from "../utils/reportListState";
import styles from "./AdminWorkspace.module.css";

// 찾은 회원의 직접 소유한 반려동물 수와 관련 신고 표. 데모와 실제가 함께 쓰고 출처와 상세 주소만 진입점에서 받는다 (#748-R3).
// 쓰는 쪽이 조회마다 key를 바꿔 다른 회원이나 같은 회원을 다시 찾으면 첫 페이지부터 읽는다
export function AdminMemberExtras({ member, source, reportHref, onDenied }: {
  member: AdminMemberRow;
  source: AdminMemberReportSource;
  reportHref: (item: AdminMemberReportItem) => string;
  onDenied: (state: "unauthorized" | "forbidden") => void;
}) {
  const [history, dispatch] = useReducer(memberReportHistory, initialReportHistory);
  const cursor = currentReportCursor(history);
  // 마지막으로 보낸 요청 번호. 개발 서버의 Strict Mode가 Effect를 한 번 더 실행해도 같은 번호의 요청은 한 건만 나간다
  const sent = useRef<number | null>(null);
  // 지금 표가 기다리는 요청 번호. 다른 회원을 찾아 이 표가 사라지면 null이다
  const latest = useRef<number | null>(history.request);
  useEffect(() => {
    latest.current = history.request;
  }, [history.request]);
  useEffect(() => () => { latest.current = null; }, []);

  useEffect(() => {
    const { request } = history;
    if (sent.current === request) return;
    sent.current = request;
    source.listReports({ memberId: member.memberId, cursor }).then(
      (page) => dispatch({ type: "settle", request, result: { state: "ready", page } }),
      (cause) => {
        const failure = reportHistoryFailure(cause);
        // 401·403은 회원 결과까지 비운다. 이미 다른 회원·페이지로 옮긴 요청의 늦은 응답이면 건드리지 않는다
        if (failure !== "error" && latest.current === request) onDenied(failure);
        else dispatch({ type: "settle", request, result: { state: failure } });
      });
    // 그 밖의 늦은 응답은 reducer가 요청 번호 비교로 버린다
  }, [history.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  const result = history.result;
  const page = result?.state === "ready" ? result.page : undefined;

  return <>
    <dl className={styles.detailList}>
      <div><dt>직접 소유한 반려동물</dt><dd>{member.ownedPetCount}마리</dd></div>
    </dl>
    <h3 id="admin-member-report-history">관련 신고와 조치</h3>
    {!result && <p role="status">관련 신고를 불러오고 있어요…</p>}
    {result?.state === "error" && <div role="alert">
      <p>일시적으로 관련 신고를 불러오지 못했어요.</p>
      <button className="button primary" type="button" onClick={() => dispatch({ type: "retry" })}>다시 시도</button>
    </div>}
    {page && (page.items.length === 0
      ? <p className={styles.muted}>이 회원과 관련된 신고가 없어요.</p>
      : <div className={styles.tableWrap}>
        <table aria-labelledby="admin-member-report-history">
          <thead><tr>{["신고 ID", "회원 관계", "접수 시각 (KST)", "상태", "처리 시각 (KST)"].map((label) =>
            <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{page.items.map((item) => <tr key={item.reportId}>
            <th scope="row"><Link href={reportHref(item)} scroll={false}>{item.reportId}</Link></th>
            <td>{memberReportRelationLabels[item.relation]}</td>
            <td className={styles.nowrap}>{formatReportTime(item.createdAt)}</td>
            <td><span className={styles.badge} data-pending={item.status === "PENDING" || undefined}>
              {reportStatusLabels[item.status]}</span></td>
            <td className={styles.nowrap}>{item.processedAt === null ? "—" : formatReportTime(item.processedAt)}</td>
          </tr>)}</tbody>
        </table>
      </div>)}
    {page && (history.cursors.length > 1 || page.nextCursor !== null)
      && <nav className={styles.pagination} aria-label="관련 신고 이력 페이지">
        <button type="button" className={styles.control} disabled={history.cursors.length === 1}
          onClick={() => dispatch({ type: "previous" })}>이전 페이지</button>
        <button type="button" className={styles.control} disabled={page.nextCursor === null} onClick={() => {
          if (page.nextCursor !== null) dispatch({ type: "next", cursor: page.nextCursor });
        }}>다음 페이지</button>
      </nav>}
  </>;
}
