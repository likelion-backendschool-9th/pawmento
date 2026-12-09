import Link from "next/link";
import { useEffect, useReducer, useRef, useState, type ReactNode } from "react";
import type { AdminMemberRow, AdminMemberSource } from "../types/adminMember";
import {
  lookupFailure, memberAccessDenied, memberLookupLoad, memberStatusLabels, type MemberLookupAction, type MemberLookupLoad,
} from "../utils/memberLookupState";
import styles from "./AdminWorkspace.module.css";

/** 검색 아래에 둘 전체 회원 목록에 넘기는 값 (#748-R5) */
export type MemberLookupListContext = {
  /** 지금 결과로 보이는 회원 ID. 목록은 이 행을 현재 행으로 표시한다 */
  selected: string | null;
  /** 그 회원 ID를 입력칸에 넣고 검색과 같은 조회를 시작한다 */
  select: (memberId: string) => void;
  /** 목록 조회가 401·403이면 회원 결과를 비우고 로그인·권한 안내로 바꾼다 */
  deny: (state: "unauthorized" | "forbidden") => void;
};

// 데모와 실제가 함께 쓰는 회원 기본 조회. 입력 규칙과 출처는 진입점에서 받는다 (#665-R2, #794)
export function AdminMemberLookup<Q, R extends AdminMemberRow>({
  source, placeholder, loginHref, initialQuery = null, initialInput, onSubmit, children, list,
}: {
  source: AdminMemberSource<Q, R>;
  placeholder: string;
  loginHref?: string;
  /** 다시 그려질 때 이어서 조회할 마지막 조건. 데모는 오류 상태·메뉴 이동 뒤에도 조건을 이어 간다 (#794-S3) */
  initialQuery?: Q | null;
  initialInput?: string;
  /** 제출한 조건을 바깥에 알린다. 형식 오류면 null이다 */
  onSubmit?: (query: Q | null) => void;
  /**
   * 찾은 회원 아래에 덧붙일 영역(소유 수와 관련 신고, #748-R3). request는 이번 조회의 번호라 같은 회원을 다시 찾아도 바뀐다.
   * deny는 덧붙인 조회가 401·403일 때 회원 결과를 비우고 로그인·권한 안내로 바꾼다. 이 회원을 찾은 조회 번호를 함께 넘겨
   * 그 뒤에 새 검색을 시작했으면 버려진다
   */
  children?: (member: R, context: {
    request: number;
    deny: (state: "unauthorized" | "forbidden") => void;
    /** 기본 정보의 계정 상태 옆에 ‘정지 중’을 붙이거나 뗀다 (#1017-R5). 이 회원을 찾은 조회 번호에만 붙는다 */
    markSuspended: (suspended: boolean) => void;
  }) => ReactNode;
  /** 조회 영역 아래에 둘 전체 회원 목록 (#748-R5) */
  list?: (context: MemberLookupListContext) => ReactNode;
}) {
  const [load, dispatch] = useReducer(
    memberLookupLoad<Q, R>, { request: 0, query: initialQuery } as MemberLookupLoad<Q, R>);
  const run = (action: MemberLookupAction<Q, R>) => dispatch(action);
  // 마지막으로 보낸 조회 번호. 개발 서버의 Strict Mode가 마운트 Effect를 한 번 더 실행해도
  // 처음 조회 조건의 요청은 한 건만 나간다. 새 검색과 다시 시도는 번호가 바뀌어 요청이 나간다 (#745-R5)
  const sent = useRef<number | null>(null);
  // 목록에서 회원을 고르면 그 회원 ID를 입력칸에 넣으므로 입력값을 상태로 둔다 (#748-R5)
  const [input, setInput] = useState(initialInput ?? "");
  // ‘정지 중’ 표시를 붙인 조회 번호. 다른 회원을 찾으면 번호가 달라 표시가 사라진다 (#1017-R5)
  const [suspendedRequest, setSuspendedRequest] = useState<number | null>(null);

  useEffect(() => {
    const { request, query } = load;
    if (query === null || load.result || sent.current === request) return;
    sent.current = request;
    // 새 검색이나 다시 시도로 번호가 바뀌면 이 요청의 늦은 응답은 reducer가 버린다
    source.lookup(query).then(
      (member) => run({ type: "settle", request, result: { state: "found", member } }),
      (cause) => run({ type: "settle", request, result: { state: lookupFailure(cause) } }));
  }, [load.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  const result = load.result;
  const loading = load.query !== null && !result;
  const invalid = result?.state === "invalid";
  const close = () => {
    run({ type: "close" });
    // 바깥에 둔 조건도 비운다. 데모는 메뉴를 돌아올 때 이 조건으로 다시 조회한다 (PR #1083 리뷰)
    onSubmit?.(null);
    setInput("");
    setSuspendedRequest(null);
    // 목록이 없는 화면이면 검색 입력칸으로 돌아간다
    const target = document.getElementById("admin-member-list") ?? document.querySelector<HTMLElement>("input[name=member]");
    target?.focus();
  };
  // 검색과 목록 고르기가 같은 조회를 시작한다
  const submit = (text: string) => {
    const query = source.parse(text);
    onSubmit?.(query);
    run(query === null ? { type: "reject" } : { type: "submit", query });
  };

  return <><section className={styles.panel} aria-labelledby="admin-member-lookup">
    <h2 id="admin-member-lookup">회원 기본 조회</h2>
    <form className={styles.filters} onSubmit={(event) => {
      event.preventDefault();
      submit(input);
    }}>
      <label className={styles.memberLookupField}>회원 ID 또는 닉네임#태그
        <input name="member" type="search" placeholder={placeholder} autoComplete="off" value={input}
          onChange={(event) => setInput(event.target.value)}
          aria-invalid={invalid || undefined} aria-describedby={invalid ? "admin-member-input-error" : undefined} />
      </label>
      <button className="button primary" type="submit">검색</button>
    </form>
    {loading && <p role="status">회원을 찾고 있어요…</p>}
    {invalid && <p className="error" id="admin-member-input-error" role="alert">
      회원 ID 또는 닉네임#태그를 입력해 주세요. 태그는 숫자 4자리예요.
    </p>}
    {result?.state === "missing" && <p role="status">일치하는 회원을 찾을 수 없어요.</p>}
    {result?.state === "error" && <div role="alert">
      <p>일시적으로 회원 정보를 불러오지 못했어요.</p>
      {/* 입력칸을 고쳤더라도 마지막으로 제출한 조건으로 다시 조회한다 (#665-S5) */}
      <button className="button primary" type="button"
        onClick={() => load.query !== null && run({ type: "submit", query: load.query })}>다시 시도</button>
    </div>}
    {result?.state === "unauthorized" && <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div>}
    {result?.state === "forbidden" && <p role="alert">관리자 권한이 필요해요.</p>}
  </section>
  {/* 찾은 회원은 검색과 다른 패널에 연다. 닫으면 입력칸과 목록의 현재 행 표시도 비우고 전체 회원 목록으로 초점을 옮긴다 (#1081) */}
  {result?.state === "found" && <section className={`${styles.panel} ${styles.memberDetail}`} aria-labelledby="admin-member-detail">
      <p className="visually-hidden" role="status">{result.member.nickname}#{result.member.tag} 회원을 찾았어요.</p>
      <div className={styles.detailHeader}>
        <h2 id="admin-member-detail">회원 상세</h2>
        <button type="button" className={styles.closeButton} aria-label="회원 상세 닫기" onClick={close}>×</button>
      </div>
      <dl className={styles.detailList}>
        {/* 누구인지 먼저 알아보도록 닉네임#태그를 맨 앞에 둔다 */}
        <div><dt>닉네임#태그</dt><dd>{result.member.nickname}#{result.member.tag}</dd></div>
        <div><dt>회원 ID</dt><dd>{result.member.memberId}</dd></div>
        {/* 필수 동의 전 계정도 조회되므로 가입 완료 시각(#751)과 구분해 ‘계정 생성 시각’이라고 쓴다 (#665-R2) */}
        <div><dt>계정 생성 시각 (KST)</dt><dd>{result.member.createdAt}</dd></div>
        {/* 계정 상태 값은 그대로 두고 지금 정지면 옆에 표시만 붙인다 (#1017-R5) */}
        <div><dt>계정 상태</dt><dd>{memberStatusLabels[result.member.status]}
          {suspendedRequest === load.request && <> <span className={styles.badge} data-pending>정지 중</span></>}</dd></div>
      </dl>
      {children?.(result.member, {
        request: load.request,
        deny: (state) => run({ type: "deny", request: load.request, state }),
        markSuspended: (suspended) => {
          const { request } = load;
          setSuspendedRequest((current) => suspended ? request : current === request ? null : current);
        },
      })}
    </section>}
  {/* 401·403 안내 중에는 앞서 불러온 목록도 보이지 않게 내린다. 다시 검색하면 목록은 첫 페이지부터 새로 읽는다 (PR #1008 리뷰) */}
  {!memberAccessDenied(load) && list?.({
    selected: result?.state === "found" ? result.member.memberId : null,
    select: (memberId) => {
      setInput(memberId);
      submit(memberId);
    },
    deny: (state) => run({ type: "block", state }),
  })}
  </>;
}
