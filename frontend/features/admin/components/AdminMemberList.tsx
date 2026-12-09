import { useEffect, useReducer, useRef } from "react";
import type { AdminMemberListSource } from "../types/adminMember";
import { initialMemberList, memberListLoad } from "../utils/memberListState";
import { memberStatusLabels } from "../utils/memberLookupState";
import { currentReportCursor, reportHistoryFailure } from "../utils/memberReportHistoryState";
import type { MemberLookupListContext } from "./AdminMemberLookup";
import styles from "./AdminWorkspace.module.css";

// 전체 회원 목록 (#748-R5). 데모와 실제가 함께 쓰고 출처만 진입점에서 받는다. 최근 가입 순 첫 페이지를 읽고,
// 행을 누르면 회원 조회가 그 회원 ID로 찾는다. 회원 결과를 보다가 페이지를 옮겨도 결과는 그대로 둔다
export function AdminMemberList({ source, selected, select, deny }: MemberLookupListContext & {
  source: AdminMemberListSource;
}) {
  const [load, dispatch] = useReducer(memberListLoad, initialMemberList);
  const cursor = currentReportCursor(load);
  // 마지막으로 보낸 요청 번호. 개발 서버의 Strict Mode가 Effect를 한 번 더 실행해도 같은 번호의 요청은 한 건만 나간다
  const sent = useRef<number | null>(null);
  // 지금 목록이 기다리는 요청 번호. 이전 페이지 요청의 늦은 401·403은 회원 결과를 건드리지 않는다
  const latest = useRef<number | null>(load.request);
  useEffect(() => {
    latest.current = load.request;
  }, [load.request]);
  useEffect(() => () => { latest.current = null; }, []);

  useEffect(() => {
    const { request } = load;
    if (sent.current === request) return;
    sent.current = request;
    source.listMembers(cursor).then(
      (page) => dispatch({ type: "settle", request, result: { state: "ready", page } }),
      (cause) => {
        const failure = reportHistoryFailure(cause);
        // 401·403은 목록과 회원 결과를 함께 비우고, 안내는 조회 영역이 보여 준다
        if (failure !== "error" && latest.current === request) deny(failure);
        dispatch({ type: "settle", request, result: { state: failure } });
      });
    // 그 밖의 늦은 응답은 reducer가 요청 번호 비교로 버린다
  }, [load.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  const result = load.result;
  if (result?.state === "unauthorized" || result?.state === "forbidden") return null;
  const page = result?.state === "ready" ? result.page : undefined;

  return <section className={`${styles.panel} ${styles.memberList}`} aria-labelledby="admin-member-list">
    {/* 회원 상세를 닫으면 초점이 여기로 온다 (#1081) */}
    <h2 id="admin-member-list" tabIndex={-1}>전체 회원</h2>
    {!result && <p role="status">회원 목록을 불러오고 있어요…</p>}
    {result?.state === "error" && <div role="alert">
      <p>일시적으로 회원 목록을 불러오지 못했어요.</p>
      <button className="button primary" type="button" onClick={() => dispatch({ type: "retry" })}>다시 시도</button>
    </div>}
    {page && (page.items.length === 0
      ? <p className={styles.muted}>가입한 회원이 없어요.</p>
      : <div className={styles.tableWrap}>
        <table aria-labelledby="admin-member-list">
          <thead><tr>{["회원 ID", "닉네임#태그", "계정 생성 시각 (KST)", "계정 상태"].map((label) =>
            <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{page.items.map((item) => {
            const current = item.memberId === selected;
            return <tr key={item.memberId}>
              <th scope="row">
                <button type="button" className={styles.rowButton} aria-current={current ? "true" : undefined}
                  onClick={() => select(item.memberId)}>{item.memberId}</button>
              </th>
              <td>{item.nickname}#{item.tag}</td>
              <td className={styles.nowrap}>{item.createdAt}</td>
              <td>{memberStatusLabels[item.status]}</td>
            </tr>;
          })}</tbody>
        </table>
      </div>)}
    {page && (load.cursors.length > 1 || page.nextCursor !== null)
      && <nav className={styles.pagination} aria-label="전체 회원 페이지">
        <button type="button" className={styles.control} disabled={load.cursors.length === 1}
          onClick={() => dispatch({ type: "previous" })}>이전 페이지</button>
        <button type="button" className={styles.control} disabled={page.nextCursor === null} onClick={() => {
          if (page.nextCursor !== null) dispatch({ type: "next", cursor: page.nextCursor });
        }}>다음 페이지</button>
      </nav>}
  </section>;
}
