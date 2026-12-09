import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useReducer, useState } from "react";
import { ApplicationError } from "@/lib/application/ApplicationError";
import { REPORT_REASON_LABELS } from "@/features/report/api/reportApi";
import {
  adminReportStatuses, type AdminReportListQuery, type AdminReportListSource, type AdminReportPage, type AdminReportRow,
  type AdminReportStatus,
} from "../types/adminReport";
import {
  formatReportTime, parseReportListSearch, previousCursor, rememberNext, reportListLoad, reportStatusLabels,
  reportTargetStateLabels, samePendingBadge, type CursorHistory, type ReportListLoad, type ReportListLoadAction,
} from "../utils/reportListState";
import styles from "./AdminWorkspace.module.css";

type Result =
  | { state: "ready"; page: AdminReportPage }
  | { state: "error" | "unauthorized" | "forbidden" };

// 데모와 실제가 함께 쓰는 신고 목록. 출처와 주소 형식만 진입점에서 받는다 (#666-R1·R2·R3)
export function AdminReportList({ source, href, rowHref, loginHref, selectedId, refresh = 0 }: {
  source: AdminReportListSource;
  href: (query: AdminReportListQuery) => string;
  /** 행 제목의 상세 링크 (#745-R1) */
  rowHref?: (row: AdminReportRow) => string;
  loginHref?: string;
  selectedId?: string | null;
  /** 바뀌면 같은 조건으로 다시 읽는다. 신고 처리 뒤에 쓴다 (#746-R2) */
  refresh?: number;
}) {
  const search = useSearchParams();
  const router = useRouter();
  const query = parseReportListSearch(search);
  const [attempt, setAttempt] = useState(0);
  const [history, setHistory] = useState<{ status: AdminReportStatus; cursors: CursorHistory }>(
    { status: query?.status ?? "PENDING", cursors: [null] });
  const key = query ? `${query.status}:${query.cursor ?? ""}:${attempt}:${refresh}` : "";
  const [load, dispatch] = useReducer(
    reportListLoad<Result>, { key: "", request: 0 } as ReportListLoad<Result>);
  // 조건이 바뀐 렌더링에서 바로 새 조회를 시작해, 같은 조건으로 돌아와도 이전 결과를 그리지 않는다
  if (query && load.key !== key) dispatch({ type: "start", key } as ReportListLoadAction<Result>);
  const status = query?.status ?? "PENDING";
  const cursors = history.status === status ? history.cursors : [null];

  // 주소의 상태나 커서가 API 형식에 맞지 않으면 요청하지 않고 대기 첫 페이지로 바꾼다 (#666-R1)
  useEffect(() => {
    if (!query) router.replace(href({ status: "PENDING", cursor: null }), { scroll: false });
  }, [query === null]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!query || load.key !== key) return;
    const { request } = load;
    const settle = (result: Result) => dispatch({ type: "settle", request, result });
    let current = true;
    source.list(query).then((page) => settle({ state: "ready", page }), (cause) => {
      const code = cause instanceof ApplicationError ? cause.code : "";
      // 401·403이면 이전 행과 커서 기록을 비운다 (#666-R3). 이미 조건이 바뀐 요청은 기록을 건드리지 않는다
      if (current && (code === "UNAUTHORIZED" || code === "FORBIDDEN")) setHistory({ status: query.status, cursors: [null] });
      settle({ state: code === "UNAUTHORIZED" ? "unauthorized" : code === "FORBIDDEN" ? "forbidden" : "error" });
    });
    // 조건을 바꾸면 이전 요청의 늦은 응답은 요청 번호 비교로 버린다
    return () => { current = false; };
  }, [load.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  if (!query) return null;
  const current = load.key === key ? load.result : undefined;
  const page = current?.state === "ready" ? current.page : undefined;
  const previous = previousCursor(cursors, query.cursor);
  const go = (cursor: string | null) => router.push(href({ status, cursor }), { scroll: false });

  return <section className={styles.panel} aria-labelledby="admin-report-list">
    <div className={styles.panelHeading}>
      <h2 id="admin-report-list">접수된 신고</h2>
      <label>신고 상태 <select value={status} onChange={(event) => {
        const next = adminReportStatuses.find((option) => option === event.target.value) ?? "PENDING";
        // 필터를 바꾸면 방문 기록을 비우고 첫 페이지를 연다
        setHistory({ status: next, cursors: [null] });
        router.push(href({ status: next, cursor: null }), { scroll: false });
      }}>
        {adminReportStatuses.map((option) => <option key={option} value={option}>{reportStatusLabels[option]}</option>)}
      </select></label>
    </div>
    {!current && <p role="status">신고를 불러오고 있어요…</p>}
    {current?.state === "error" && <div role="alert">
      <p>일시적으로 신고 목록을 불러오지 못했어요.</p>
      <button className="button primary" type="button" onClick={() => setAttempt((value) => value + 1)}>다시 시도</button>
    </div>}
    {current?.state === "unauthorized" && <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div>}
    {current?.state === "forbidden" && <p role="alert">관리자 권한이 필요해요.</p>}
    {page && (page.items.length ? <ReportRows rows={page.items} labelledBy="admin-report-list" rowHref={rowHref} selectedId={selectedId} />
      : <p role="status">조건에 맞는 신고가 없어요.</p>)}
    {page && <nav className={styles.pagination} aria-label="신고 목록 페이지">
      {query.cursor !== null && (previous !== undefined
        ? <button type="button" className={styles.control} onClick={() => go(previous)}>이전 페이지</button>
        : <button type="button" className={styles.control} onClick={() => go(null)}>첫 페이지로</button>)}
      <button type="button" className={styles.control} disabled={page.nextCursor === null} onClick={() => {
        if (page.nextCursor === null) return;
        setHistory({ status, cursors: rememberNext(cursors, query.cursor, page.nextCursor) });
        go(page.nextCursor);
      }}>다음 페이지</button>
    </nav>}
  </section>;
}

// 신고 목록과 운영 현황의 최근 신고가 같은 행 규칙을 쓴다. 표 이름은 쓰는 쪽의 제목 id로 받는다 (#666-R2, #752-R2)
export function ReportRows({ rows, labelledBy, rowHref, selectedId }: {
  rows: AdminReportRow[];
  labelledBy: string;
  rowHref?: (row: AdminReportRow) => string;
  selectedId?: string | null;
}) {
  return <div className={styles.tableWrap}><table className={styles.reportTable} aria-labelledby={labelledBy}>
    <thead><tr>{["신고 당시 제목", "사유", "접수 시각 (KST)", "신고 상태", "대상 상태"].map((label) =>
      <th key={label} scope="col">{label}</th>)}</tr></thead>
    <tbody>{rows.map((row) => {
      // 만료 여부는 제목이 비었는지가 아니라 snapshotExpired로 판단한다 (#666-R2)
      const title = row.snapshotExpired ? "보관 기간이 지나 제목을 볼 수 없어요" : row.snapshotTitle;
      const badge = samePendingBadge(row);
      return <tr key={row.reportId}>
        <th scope="row">{rowHref
          ? <Link href={rowHref(row)} scroll={false} aria-current={row.reportId === selectedId ? "true" : undefined}>{title}</Link>
          : row.snapshotExpired ? <span className={styles.muted}>{title}</span> : title}
        {badge && <span className={styles.sameBadges}><span className={styles.badge} data-pending>{badge}</span></span>}</th>
        <td>{REPORT_REASON_LABELS[row.reasonType]}</td>
        <td className={styles.nowrap}>{formatReportTime(row.createdAt)}</td>
        <td><span className={styles.badge} data-pending={row.status === "PENDING" || undefined}>{reportStatusLabels[row.status]}</span></td>
        <td>{reportTargetStateLabels[row.targetState]}</td>
      </tr>;
    })}</tbody>
  </table></div>;
}
