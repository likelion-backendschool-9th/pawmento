import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApplicationError } from "@/lib/application/ApplicationError";
import {
  inquiryStatusFilters, type AdminInquiryDetailRow, type AdminInquiryListResult, type AdminInquirySource,
  type InquiryStatusFilter,
} from "../types/adminInquiry";
import {
  answerLength, normalizeAnswerInput, parseInquiryId, readInquirySearch, revocationAnswerTemplate, revocationOutcomeLabels,
} from "../utils/inquiryListState";
import { processRevocationAndReload, revocationJobView } from "../utils/inquiryRevocationProcess";
import { PreviewPagination } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

export type InquiryHref = (target?: { status?: InquiryStatusFilter; page?: number; inquiryId?: number }) => string;
type Denied = "UNAUTHORIZED" | "FORBIDDEN";
type ListResult = { state: "ready"; data: AdminInquiryListResult } | { state: "error" };

const answerError = "답변은 앞뒤 공백을 빼고 1~2,000자로 입력해 주세요.";
const notFound = "해당 문의를 찾을 수 없어요.";
const versionConflict = "다른 관리자가 먼저 바꿨어요. 최신 문의를 불러와 확인한 뒤 다시 저장해 주세요.";
// 철회 처리 뒤 다시 읽은 문의를 다른 관리자가 먼저 바꿨을 때. 최신 답변은 이미 아래에 보인다 (PR #1085 리뷰)
const changedAfterProcessNotice = "이 문의를 연 뒤 다른 관리자가 먼저 바꿨어요. 아래 최신 답변을 확인한 뒤 저장해 주세요.";
const statusLabels: Record<AdminInquiryDetailRow["status"], string> = { WAITING: "답변 대기", ANSWERED: "답변 완료", CLOSED: "종료" };

const errorCode = (cause: unknown) => cause instanceof ApplicationError ? cause.code : "";
const deniedCode = (code: string): Denied | null => code === "UNAUTHORIZED" || code === "FORBIDDEN" ? code : null;

// 데모와 실제가 함께 쓰는 문의 관리 화면. 출처와 주소 형식만 진입점에서 받는다 (#956-R3·R4, 질문 관리와 같은 방식)
export function AdminInquiryManager({ source, href, loginHref, onOpenMember }: {
  source: AdminInquirySource;
  href: InquiryHref;
  loginHref?: string;
  onOpenMember?: (memberId: string) => void;
}) {
  const search = useSearchParams();
  const router = useRouter();
  const { status, page: requestedPage } = readInquirySearch(search);
  const selectedParam = search.get("inquiry");
  const selectedId = parseInquiryId(selectedParam);
  // 401·403을 받으면 목록·상세·입력 중인 답변을 모두 내리고 안내만 남긴다 (#956-R5)
  const [denied, setDenied] = useState<Denied | null>(null);
  const [refresh, setRefresh] = useState(0);
  const [list, setList] = useState<{ key: string; result: ListResult } | null>(null);
  const listKey = `${status}\n${requestedPage}\n${refresh}`;

  useEffect(() => {
    if (denied) return;
    let current = true;
    source.list(status, requestedPage).then((data) => {
      if (current) setList({ key: listKey, result: { state: "ready", data } });
    }, (cause) => {
      // 조건이나 쪽을 바꾼 뒤 늦게 온 이전 요청의 결과는 버린다
      if (!current) return;
      const block = deniedCode(errorCode(cause));
      if (block) return setDenied(block);
      setList({ key: listKey, result: { state: "error" } });
    });
    return () => { current = false; };
  }, [listKey, source, denied]); // eslint-disable-line react-hooks/exhaustive-deps

  if (denied) return <section className={styles.panel} aria-labelledby="admin-inquiry-list">
    <h2 id="admin-inquiry-list">문의 목록</h2>
    {denied === "UNAUTHORIZED" ? <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div> : <p role="alert">관리자 권한이 필요해요.</p>}
  </section>;

  const current = list?.key === listKey ? list.result : undefined;
  const data = current?.state === "ready" ? current.data : null;
  const page = data?.page ?? requestedPage;
  const link = (inquiryId?: number) => href({ status, page, inquiryId });
  const reloadList = () => setRefresh((value) => value + 1);

  return <div className={selectedParam ? styles.dashboardGrid : undefined}>
    <section className={styles.panel} aria-labelledby="admin-inquiry-list">
      <div className={styles.panelHeading}>
        <h2 id="admin-inquiry-list">문의 목록</h2>
      </div>
      <div className={styles.filters}>
        <label>문의 상태 <select value={status} onChange={(event) => router.push(
          href({ status: event.target.value as InquiryStatusFilter, inquiryId: selectedId ?? undefined }), { scroll: false })}>
          {inquiryStatusFilters.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
        </select></label>
      </div>
      {!current && <p role="status">문의를 불러오고 있어요…</p>}
      {current?.state === "error" && <div role="alert">
        <p>일시적으로 문의 목록을 불러오지 못했어요.</p>
        <button className="button primary" type="button" onClick={reloadList}>다시 시도</button>
      </div>}
      {data && (data.items.length ? <div className={styles.tableWrap}><table aria-labelledby="admin-inquiry-list">
        <thead><tr>{["ID", "유형", "제목", "보낸 회원", "보낸 시각", "상태", "답변 시각"].map((label) => <th key={label} scope="col"
          className={label === "제목" ? undefined : styles.nowrap}>{label}</th>)}</tr></thead>
        <tbody>{data.items.map((item) => <tr key={item.id}>
          <th scope="row">{item.id}</th>
          <td className={styles.nowrap}>{item.category}
            {/* 위치 철회 문의는 처리 기한을 함께 보이고, 기한이 지난 답변 대기는 강조한다 (#956-R6) */}
            {item.deadline && <><br />{item.overdue
              ? <span className={styles.badge} data-pending>기한 지남 · {item.deadline}</span>
              : <span className={styles.muted}>기한 {item.deadline}</span>}</>}
          </td>
          <td><Link href={link(item.id)} scroll={false} aria-current={item.id === selectedId ? "true" : undefined}>{item.title}</Link></td>
          <td className={styles.nowrap}>{item.memberName}</td>
          <td className={styles.nowrap}>{item.createdAt}</td>
          <td><span className={styles.badge} data-pending={item.status === "WAITING" ? true : undefined}>{statusLabels[item.status]}</span></td>
          <td className={styles.nowrap}>{item.answeredAt ?? "—"}</td>
        </tr>)}</tbody>
      </table></div> : <p role="status">{status === "WAITING" ? "답변을 기다리는 문의가 없어요." : "조건에 맞는 문의가 없어요."}</p>)}
      {data && <PreviewPagination page={data.page} pageCount={data.pageCount} label="문의 목록 페이지"
        onChange={(next) => router.push(href({ status, page: next, inquiryId: selectedId ?? undefined }), { scroll: false })} />}
    </section>
    {selectedParam && <section className={styles.panel} aria-labelledby="admin-inquiry-detail">
      <div className={styles.panelHeading}>
        <h2 id="admin-inquiry-detail">문의 상세</h2>
        <Link href={link()} scroll={false}>문의 목록으로</Link>
      </div>
      {selectedId ? <InquiryDetailLoader key={selectedId} id={selectedId} source={source} onDenied={setDenied}
        onChanged={reloadList} onOpenMember={onOpenMember} /> : <p>{notFound}</p>}
    </section>}
  </div>;
}

// 화면이 사라진 뒤 도착한 응답은 반영하지 않는다. 계정·세션이 바뀌면 관리자 화면 전체가 다시 그려진다
function useMounted() {
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  return mounted;
}

type DetailState = { status: "loading" } | { status: "error" } | { status: "missing" } | { status: "ready"; inquiry: AdminInquiryDetailRow };

function InquiryDetailLoader({ id, source, onDenied, ...props }: {
  id: number;
  source: AdminInquirySource;
  onDenied: (code: Denied) => void;
  onChanged: () => void;
  onOpenMember?: (memberId: string) => void;
}) {
  const [state, setState] = useState<DetailState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let current = true;
    source.get(id).then((inquiry) => {
      if (current) setState({ status: "ready", inquiry });
    }, (cause) => {
      if (!current) return;
      const code = errorCode(cause);
      const block = deniedCode(code);
      if (block) return onDenied(block);
      setState({ status: code === "NOT_FOUND" ? "missing" : "error" });
    });
    return () => { current = false; };
  }, [id, source, attempt]); // eslint-disable-line react-hooks/exhaustive-deps

  if (state.status === "loading") return <p role="status">문의를 불러오고 있어요…</p>;
  if (state.status === "missing") return <p>{notFound}</p>;
  if (state.status === "error") return <div role="alert">
    <p>일시적으로 문의를 불러오지 못했어요.</p>
    <button className="button primary" type="button" onClick={() => {
      setState({ status: "loading" });
      setAttempt((value) => value + 1);
    }}>다시 시도</button>
  </div>;
  return <InquiryDetail inquiry={state.inquiry} source={source} onDenied={onDenied} {...props} />;
}

function InquiryDetail({ inquiry, source, onDenied, onChanged, onOpenMember }: {
  inquiry: AdminInquiryDetailRow;
  source: AdminInquirySource;
  onDenied: (code: Denied) => void;
  onChanged: () => void;
  onOpenMember?: (memberId: string) => void;
}) {
  const mounted = useMounted();
  const title = useRef<HTMLHeadingElement>(null);
  // 상세가 읽은 원본. 저장할 때 이 version을 보내고, 최신 불러오기 전에는 다른 관리자의 변경을 반영하지 않는다 (#956-R4)
  const [loaded, setLoaded] = useState(inquiry);
  const [draft, setDraft] = useState(inquiry.answer ?? "");
  // 저장을 막은 충돌 안내. version 충돌은 기본 문구, 종료·철회 미처리는 서버 문구다. 어느 쪽이든 최신 불러오기로 지금 상태를 읽는다
  const [conflict, setConflict] = useState<string | null>(null);
  const [latestShown, setLatestShown] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  // 철회 처리 뒤 상세 다시 읽기가 실패해 처리 응답의 작업 상태를 보이는 중인지 (#1019-R2)
  const [jobFromProcess, setJobFromProcess] = useState(false);
  useEffect(() => { title.current?.focus(); }, []);

  // 실패한 저장은 자동으로 다시 보내지 않는다. 입력은 그대로 두고 오류 종류에 맞게 안내만 바꾼다 (#956-R4)
  function fail(cause: unknown, fallback: string) {
    const code = errorCode(cause);
    const block = deniedCode(code);
    // 권한 거절은 상세를 닫았어도 상위 화면에서 처리해 데이터를 비운다 (#956-R5)
    if (block) return onDenied(block);
    if (!mounted.current) return;
    setPending(false);
    if (code === "VALIDATION") return setError(cause instanceof ApplicationError && cause.message ? cause.message : answerError);
    if (code === "CONFLICT") return setConflict(versionConflict);
    // 종료됐거나 철회를 먼저 처리해야 하는 문의는 서버 문구를 보이고, 최신 불러오기로 지금 상태를 읽게 한다 (#956-R4·R6)
    if (code === "INQUIRY_CLOSED" || code === "INQUIRY_REVOCATION_REQUIRED")
      return setConflict(cause instanceof ApplicationError && cause.message ? cause.message : versionConflict);
    setMessage(code === "NOT_FOUND" ? notFound : fallback);
  }

  // 위치 철회 처리 (#956-R6). 결과 안내와 답변 문구는 처리 응답으로 정하고, 상세는 한 번 다시 읽어 작업의 지금 상태를 보인다 (#1019-R2).
  // 다시 읽기가 끝날 때까지 저장을 막아 늦은 응답이 저장 결과를 덮지 않게 한다. 입력 중인 답변은 지우지 않는다.
  // 다시 읽기가 실패하면 처리 응답의 version으로 답할 수 있다. 실패는 자동으로 다시 보내지 않는다.
  // 이 화면이 읽은 뒤 다른 관리자가 먼저 답했으면(처리 전이든 처리와 다시 읽기 사이든) 문구를 채우지 않는다.
  // 다시 읽었으면 최신 불러오기 뒤와 같이 최신 답변과 충돌 안내를 보이고, 다시 읽지 못했으면 충돌 안내와 최신 불러오기만 보인다.
  // 관리자가 최신 답변을 확인한 뒤에만 그 version으로 저장한다 (PR #1085 리뷰)
  function processRevocation() {
    const revocation = loaded.locationRevocation;
    if (pending || !revocation) return;
    setPending(true);
    setMessage("");
    processRevocationAndReload(source, loaded).then(({ processed, inquiry, fromProcessResponse, changedAfterProcess, reloadError }) => {
      // 탈퇴 회원이면 종료로 바뀌어 목록에서 빠지므로 상세를 닫았어도 목록을 다시 읽는다
      onChanged();
      const block = deniedCode(errorCode(reloadError));
      if (block) return onDenied(block);
      if (!mounted.current) return;
      setPending(false);
      setLoaded(inquiry);
      setJobFromProcess(fromProcessResponse);
      setMessage(`철회 처리 결과: ${revocationOutcomeLabels[processed.outcome]}`);
      if (changedAfterProcess) {
        // 최신 답변을 읽었으면 바로 보이고, 읽지 못했으면 최신 불러오기를 거쳐야 저장할 수 있다 (PR #1085 리뷰)
        if (fromProcessResponse) return setConflict(versionConflict);
        setLatestShown(true);
        return setConflict(changedAfterProcessNotice);
      }
      const template = revocationAnswerTemplate(processed.outcome, revocation.eraseStoredLocations);
      if (template) setDraft((current) => (current.trim() ? current : template));
    }, (cause) => {
      const code = errorCode(cause);
      const block = deniedCode(code);
      if (block) return onDenied(block);
      if (!mounted.current) return;
      setPending(false);
      setMessage(code === "NOT_FOUND" ? notFound
        : code === "VALIDATION" && cause instanceof ApplicationError && cause.message ? cause.message
          : "일시적으로 철회를 처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    });
  }

  function save() {
    if (pending) return;
    setMessage("");
    const answer = normalizeAnswerInput(draft);
    if (!answer) return setError(answerError);
    setError("");
    setPending(true);
    source.answer(loaded.id, loaded.version, answer).then((saved) => {
      // 답변하면 답변 대기 목록에서 빠지므로 상세를 닫았어도 목록을 다시 읽는다 (#956-S2)
      onChanged();
      if (!mounted.current) return;
      setPending(false);
      setLoaded(saved);
      setJobFromProcess(false);
      setDraft((current) => (current === draft ? saved.answer ?? "" : current));
      setConflict(null);
      setLatestShown(false);
      setMessage(loaded.status === "ANSWERED" ? "답변을 수정했어요." : "답변을 저장했어요.");
    }, (cause) => fail(cause, "일시적으로 답변을 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요."));
  }

  // 최신 문의는 상세 조회로만 다시 읽고 입력칸은 그대로 둔다. 다시 저장하면 새로 읽은 version을 쓴다 (#956-S5)
  function loadLatest() {
    if (pending) return;
    setPending(true);
    source.get(loaded.id).then((latest) => {
      if (!mounted.current) return;
      setPending(false);
      setLoaded(latest);
      setJobFromProcess(false);
      setConflict(null);
      setLatestShown(true);
      // 목록의 상태·답변 시각도 최신으로 맞춘다
      onChanged();
    }, (cause) => fail(cause, "최신 문의를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요."));
  }

  const simulate = source.simulateOtherAnswer;
  const closed = loaded.status === "CLOSED";
  const revocation = loaded.locationRevocation;
  // 위치 철회 문의는 철회를 처리하기 전에는 답변 입력칸을 열지 않는다. 서버도 409로 막는다 (#956-R4·R6)
  const awaitingRevocation = revocation !== null && revocation.outcome === null;
  const job = revocation && revocation.outcome ? revocationJobView(revocation, jobFromProcess) : null;
  return <>
    <h3 ref={title} tabIndex={-1}>{loaded.title}</h3>
    {/* 신고 상세와 같은 정보 칸이다. 보낸 회원은 회원 조회로 넘긴다 (#956-R3, #745-R5) */}
    <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
      <div><dt>문의 ID</dt><dd>{loaded.id}</dd></div>
      <div><dt>유형</dt><dd>{loaded.category}</dd></div>
      <div><dt>보낸 회원</dt><dd>
        {loaded.memberName} (ID {loaded.memberId}){onOpenMember && <> <button className={styles.control} type="button"
          aria-label={`보낸 회원 ${loaded.memberId} 보기`} onClick={() => onOpenMember(loaded.memberId)}>회원 보기</button></>}
      </dd></div>
      <div><dt>보낸 시각 (KST)</dt><dd>{loaded.createdAt}</dd></div>
      <div><dt>상태</dt><dd>{statusLabels[loaded.status]}</dd></div>
      {loaded.answeredAt && <div><dt>답변 시각 (KST)</dt><dd>{loaded.answeredAt}</dd></div>}
      {loaded.answeredBy && <div><dt>답변한 관리자 ID</dt><dd>{loaded.answeredBy}</dd></div>}
    </dl>
    <section className={styles.reportSnapshot} aria-labelledby="admin-inquiry-content">
      <h3 id="admin-inquiry-content">문의 내용</h3>
      <p>{loaded.content || "내용 없이 보낸 문의예요."}</p>
    </section>
    {revocation && <section className={styles.reportSnapshot} aria-labelledby="admin-inquiry-revocation">
      <h3 id="admin-inquiry-revocation">위치정보 동의 철회</h3>
      <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
        <div><dt>저장 위치 삭제</dt><dd>{revocation.eraseStoredLocations ? "요청함" : "요청하지 않음"}</dd></div>
        {loaded.deadline && <div><dt>처리 기한 (KST)</dt><dd>{loaded.deadline}{loaded.overdue && " · 기한 지남"}</dd></div>}
        {revocation.outcome && <>
          <div><dt>처리 결과</dt><dd>{revocationOutcomeLabels[revocation.outcome]}</dd></div>
          <div><dt>처리 시각 (KST)</dt><dd>{revocation.processedAt}</dd></div>
          <div><dt>처리한 관리자 ID</dt><dd>{revocation.processedBy}</dd></div>
          {/* 상세 조회로 읽은 작업 상태는 지금 상태다. 처리 뒤 다시 읽기가 실패한 동안만 처리 당시 값이다 (#1019-R2) */}
          {job && <div><dt>{job.label}</dt><dd>{job.value}</dd></div>}
        </>}
      </dl>
      {job?.note && <p className={styles.muted}>{job.note}</p>}
      {awaitingRevocation && !closed && <>
        <p className={styles.muted}>철회를 처리한 뒤 답변할 수 있어요. 처리 결과에 맞는 답변 문구가 입력칸에 채워져요.</p>
        <div className={styles.filters}>
          <button className="button primary" type="button" disabled={pending} onClick={processRevocation}>철회 처리</button>
        </div>
      </>}
    </section>}
    {latestShown && <section className={styles.reportSnapshot} aria-labelledby="admin-inquiry-latest">
      <h3 id="admin-inquiry-latest">최신 답변</h3>
      <p>{loaded.answer ?? "아직 저장된 답변이 없어요."}</p>
      {loaded.answeredAt && <p className={styles.muted}>{statusLabels[loaded.status]} · 답변 {loaded.answeredAt} (KST)</p>}
    </section>}
    {conflict && <div role="alert">
      <p className="error">{conflict}</p>
      <button className={styles.control} type="button" disabled={pending} onClick={loadLatest}>최신 불러오기</button>
    </div>}
    {closed ? <p role="status">회원이 탈퇴해 답변 없이 종료된 문의예요.</p> : awaitingRevocation ? null : <form className={styles.form} onSubmit={(event) => {
      event.preventDefault();
      save();
    }}>
      <label>답변 내용<textarea name="answer" rows={6} value={draft} onChange={(event) => {
        setDraft(event.target.value);
        setError("");
      }} aria-invalid={error ? true : undefined} aria-describedby={error ? "admin-inquiry-answer-error" : "admin-inquiry-answer-count"} /></label>
      <p className={styles.muted} id="admin-inquiry-answer-count">{answerLength(draft).toLocaleString("ko-KR")} / 2,000</p>
      {error && <p className="error" id="admin-inquiry-answer-error" role="alert">{error}</p>}
      <div className={styles.filters}>
        <button className="button primary" type="submit" disabled={pending}>{loaded.answer === null ? "답변 저장" : "답변 수정"}</button>
      </div>
    </form>}
    {message && <p role="status">{message}</p>}
    {simulate && !closed && !awaitingRevocation && <p className={styles.muted}>
      <button className={styles.control} type="button" disabled={pending} onClick={() => {
        void simulate(loaded.id).then(() => {
          onChanged();
          if (!mounted.current) return;
          setMessage("예시로 다른 관리자가 이 문의에 먼저 답했어요.");
        });
      }}>다른 관리자 답변 재현</button> 저장 충돌을 확인하는 예시 동작이에요.
    </p>}
  </>;
}
