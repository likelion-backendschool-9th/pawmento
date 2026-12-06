import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApplicationError } from "@/lib/application/ApplicationError";
import {
  questionModeFilters, questionStatusFilters, type AdminQuestionChange, type AdminQuestionListResult, type AdminQuestionRow,
  type AdminQuestionSource, type QuestionListFilter, type QuestionMode,
} from "../types/adminQuestion";
import { draftAfterSave, normalizeQuestionInput, parseQuestionId, parseQuestionSearch, readQuestionSearch } from "../utils/questionListState";
import { PreviewPagination } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

export type QuestionHref = (target?: { filter?: QuestionListFilter; page?: number; questionId?: number | "new" }) => string;
type Denied = "UNAUTHORIZED" | "FORBIDDEN";
type ListResult =
  | { state: "ready"; data: AdminQuestionListResult }
  | { state: "error" }
  | { state: "search-invalid"; previous: AdminQuestionListResult | null };

const textError = "질문 문구를 앞뒤 공백을 빼고 1~300자로 입력해 주세요.";
const searchError = "검색어는 앞뒤 공백을 빼고 300자까지 입력할 수 있어요.";
const notFound = "해당 질문을 찾을 수 없어요.";

const errorCode = (cause: unknown) => cause instanceof ApplicationError ? cause.code : "";
const deniedCode = (code: string): Denied | null => code === "UNAUTHORIZED" || code === "FORBIDDEN" ? code : null;
const shownList = (result?: ListResult) =>
  result?.state === "ready" ? result.data : result?.state === "search-invalid" ? result.previous : null;

// 데모와 실제가 함께 쓰는 질문 관리 화면. 출처와 주소 형식만 진입점에서 받는다 (#800, #750-R1·R2·R3)
export function AdminQuestionManager({ source, href, loginHref }: {
  source: AdminQuestionSource;
  href: QuestionHref;
  loginHref?: string;
}) {
  const search = useSearchParams();
  const router = useRouter();
  const { filter, page: requestedPage, searchInvalid } = readQuestionSearch(search);
  const selectedParam = search.get("question");
  const selectedId = parseQuestionId(selectedParam);
  const creating = selectedId === "new";
  // 401·403을 받으면 목록·상세·입력 중인 문구를 모두 내리고 안내만 남긴다 (#750-R3)
  const [denied, setDenied] = useState<Denied | null>(null);
  const [refresh, setRefresh] = useState(0);
  const [list, setList] = useState<{ key: string; result: ListResult } | null>(null);
  const [createdId, setCreatedId] = useState<number | null>(null);
  const listKey = `${filter.q}\n${filter.mode}\n${filter.status}\n${requestedPage}\n${refresh}`;

  useEffect(() => {
    if (denied) return;
    let current = true;
    source.list(filter, requestedPage).then((data) => {
      if (!current) return;
      setList({ key: listKey, result: { state: "ready", data } });
    }, (cause) => {
      // 조건이나 쪽을 바꾼 뒤 늦게 온 이전 요청의 결과는 버린다 (#750-R3)
      if (!current) return;
      const code = errorCode(cause);
      const block = deniedCode(code);
      if (block) return setDenied(block);
      // 검색어를 보낸 요청의 400만 검색어 오류로 안내하고 직전 목록을 유지한다 (#750-R1)
      setList((previous) => ({
        key: listKey,
        result: code === "VALIDATION" && filter.q ? { state: "search-invalid", previous: shownList(previous?.result) } : { state: "error" },
      }));
    });
    return () => { current = false; };
  }, [listKey, source, denied]); // eslint-disable-line react-hooks/exhaustive-deps

  if (denied) return <section className={styles.panel} aria-labelledby="admin-question-list">
    <h2 id="admin-question-list">질문 목록</h2>
    {denied === "UNAUTHORIZED" ? <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div> : <p role="alert">관리자 권한이 필요해요.</p>}
  </section>;

  const current = list?.key === listKey ? list.result : undefined;
  const data = shownList(current);
  const page = data?.page ?? requestedPage;
  const link = (questionId?: number | "new") => href({ filter, page, questionId });
  const reloadList = () => setRefresh((value) => value + 1);

  return <div className={selectedParam ? styles.dashboardGrid : undefined}>
    <section className={styles.panel} aria-labelledby="admin-question-list">
      <div className={styles.panelHeading}>
        <h2 id="admin-question-list">질문 목록</h2>
        <Link href={link("new")} scroll={false}>새 질문 등록</Link>
      </div>
      <QuestionSearchForm key={search.toString()} filter={filter}
        initialError={searchInvalid || current?.state === "search-invalid" ? searchError : ""}
        onSearch={(next) => router.push(href({ filter: next, questionId: selectedId ?? undefined }), { scroll: false })} />
      {!current && <p role="status">질문을 불러오고 있어요…</p>}
      {current?.state === "error" && <div role="alert">
        <p>일시적으로 질문 목록을 불러오지 못했어요.</p>
        <button className="button primary" type="button" onClick={reloadList}>다시 시도</button>
      </div>}
      {data && (data.items.length ? <div className={styles.tableWrap}><table aria-labelledby="admin-question-list">
        <thead><tr>{["ID", "모드", "문구", "상태", "수정 시각"].map((label) => <th key={label} scope="col" className={label === "문구" ? undefined : styles.nowrap}>{label}</th>)}</tr></thead>
        <tbody>{data.items.map((item) => <tr key={item.id}>
          <th scope="row">{item.id}</th>
          <td className={styles.nowrap}>{item.mode}</td>
          <td><Link href={link(item.id)} scroll={false}
            aria-current={item.id === selectedId ? "true" : undefined}>{item.text}</Link></td>
          <td><span className={styles.badge}>{item.enabled ? "활성" : "비활성"}</span></td>
          <td>{item.updatedAt}</td>
        </tr>)}</tbody>
      </table></div> : <p role="status">조건에 맞는 질문이 없어요.</p>)}
      {data && <PreviewPagination page={data.page} pageCount={data.pageCount} label="질문 목록 페이지"
        onChange={(next) => router.push(href({ filter, page: next, questionId: selectedId ?? undefined }), { scroll: false })} />}
    </section>
    {selectedParam && <section className={styles.panel} aria-labelledby="admin-question-detail">
      <div className={styles.panelHeading}>
        <h2 id="admin-question-detail">{creating ? "질문 등록" : "질문 상세"}</h2>
        <Link href={link()} scroll={false}>질문 목록으로</Link>
      </div>
      {creating ? <QuestionCreateForm source={source} onDenied={setDenied} onCreated={(question, stillOpen) => {
        // 등록 화면을 닫았어도 목록은 다시 읽고, 등록한 상세로 옮기는 것은 등록 화면에 머물러 있을 때만 한다 (#750-R2, #830 리뷰)
        reloadList();
        if (!stillOpen) return;
        setCreatedId(question.id);
        router.push(link(question.id), { scroll: false });
      }} /> : selectedId ? <QuestionDetailLoader key={selectedId} id={selectedId} source={source} onDenied={setDenied}
        onChanged={reloadList} initialMessage={createdId === selectedId ? "질문을 등록했어요." : ""}
        onInitialMessageShown={() => setCreatedId(null)} /> : <p>{notFound}</p>}
    </section>}
  </div>;
}

// 목록 주소가 바뀔 때마다 다시 만들어 이전 검색어 오류가 다른 목록에 남지 않게 한다.
function QuestionSearchForm({ filter, initialError, onSearch }: {
  filter: QuestionListFilter;
  initialError: string;
  onSearch: (filter: QuestionListFilter) => void;
}) {
  const [typedError, setError] = useState("");
  // 주소의 301자 검색어와 서버의 검색어 400은 목록 쪽에서 알려 준다 (#750-R1)
  const error = typedError || initialError;
  return <>
    <form className={styles.filters} onSubmit={(event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      const q = parseQuestionSearch(String(form.get("q") ?? ""));
      if (q.status === "invalid") return setError(searchError);
      setError("");
      onSearch(readQuestionSearch(new URLSearchParams({ q: q.q, mode: String(form.get("mode")), status: String(form.get("status")) })).filter);
    }}>
      <label>문구 <input name="q" type="search" defaultValue={filter.q} aria-invalid={error ? true : undefined}
        aria-describedby={error ? "admin-question-search-error" : undefined} /></label>
      <label>모드 <select name="mode" defaultValue={filter.mode}>
        {questionModeFilters.map((option) => <option key={option}>{option}</option>)}
      </select></label>
      <label>상태 <select name="status" defaultValue={filter.status}>
        {questionStatusFilters.map((option) => <option key={option}>{option}</option>)}
      </select></label>
      <button className="button primary" type="submit">검색</button>
    </form>
    {error && <p className="error" id="admin-question-search-error" role="alert">{error}</p>}
  </>;
}

// 화면이 사라진 뒤 도착한 응답은 반영하지 않는다. 계정·세션이 바뀌면 관리자 화면 전체가 다시 그려진다 (#750-R3)
function useMounted() {
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  return mounted;
}

function QuestionCreateForm({ source, onCreated, onDenied }: {
  source: AdminQuestionSource;
  onCreated: (question: AdminQuestionRow, stillOpen: boolean) => void;
  onDenied: (code: Denied) => void;
}) {
  const mounted = useMounted();
  const [error, setError] = useState("");
  const [pending, setPending] = useState(false);
  return <form className={styles.form} onSubmit={(event) => {
    event.preventDefault();
    if (pending) return;
    const form = new FormData(event.currentTarget);
    const mode: QuestionMode = form.get("mode") === "정원" ? "정원" : "일상";
    const text = normalizeQuestionInput(String(form.get("text") ?? ""));
    if (!text) return setError(textError);
    setPending(true);
    source.create(mode, text).then((question) => onCreated(question, mounted.current), (cause) => {
      const code = errorCode(cause);
      const block = deniedCode(code);
      // 권한 거절은 등록 화면을 닫았어도 상위 화면에서 처리해 데이터를 비운다 (#750-R3, #830 리뷰)
      if (block) return onDenied(block);
      if (!mounted.current) return;
      setPending(false);
      // 입력 오류와 일시 오류 모두 입력을 지우지 않는다 (#750-R2)
      setError(code === "VALIDATION" ? textError : "일시적으로 질문을 등록하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    });
  }}>
    <label>질문 모드<select name="mode"><option>일상</option><option>정원</option></select></label>
    <label>질문 문구<textarea name="text" rows={4} onChange={() => setError("")}
      aria-invalid={error ? true : undefined} aria-describedby={error ? "admin-question-create-error" : undefined} /></label>
    {error && <p className="error" id="admin-question-create-error" role="alert">{error}</p>}
    <button className="button primary" type="submit" disabled={pending}>질문 등록</button>
  </form>;
}

type DetailState = { status: "loading" } | { status: "error" } | { status: "missing" } | { status: "ready"; question: AdminQuestionRow };

function QuestionDetailLoader({ id, source, onDenied, ...props }: {
  id: number;
  source: AdminQuestionSource;
  onDenied: (code: Denied) => void;
  onChanged: () => void;
  initialMessage: string;
  onInitialMessageShown: () => void;
}) {
  const [state, setState] = useState<DetailState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let current = true;
    source.get(id).then((question) => {
      if (current) setState({ status: "ready", question });
    }, (cause) => {
      if (!current) return;
      const code = errorCode(cause);
      const block = deniedCode(code);
      if (block) return onDenied(block);
      setState({ status: code === "NOT_FOUND" ? "missing" : "error" });
    });
    return () => { current = false; };
  }, [id, source, attempt]); // eslint-disable-line react-hooks/exhaustive-deps

  if (state.status === "loading") return <p role="status">질문을 불러오고 있어요…</p>;
  if (state.status === "missing") return <p>{notFound}</p>;
  if (state.status === "error") return <div role="alert">
    <p>일시적으로 질문을 불러오지 못했어요.</p>
    <button className="button primary" type="button" onClick={() => {
      setState({ status: "loading" });
      setAttempt((value) => value + 1);
    }}>다시 시도</button>
  </div>;
  return <QuestionDetail question={state.question} source={source} onDenied={onDenied} {...props} />;
}

function QuestionDetail({ question, source, onDenied, onChanged, initialMessage, onInitialMessageShown }: {
  question: AdminQuestionRow;
  source: AdminQuestionSource;
  onDenied: (code: Denied) => void;
  onChanged: () => void;
  initialMessage: string;
  onInitialMessageShown: () => void;
}) {
  const mounted = useMounted();
  const title = useRef<HTMLHeadingElement>(null);
  // 상세가 읽은 원본. 저장할 때 이 버전을 보내고, 최신 불러오기 전에는 다른 관리자의 변경을 반영하지 않는다.
  const [loaded, setLoaded] = useState(question);
  const [draft, setDraft] = useState(question.text);
  const [conflict, setConflict] = useState(false);
  const [latestShown, setLatestShown] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState(initialMessage);
  const [pending, setPending] = useState(false);
  useEffect(() => {
    title.current?.focus();
    // 등록 안내는 처음 연 상세에서 한 번만 보여 준다.
    if (initialMessage) onInitialMessageShown();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  // 실패한 변경은 자동으로 다시 보내지 않는다. 오류 종류에 맞게 안내만 바꾼다 (#750-R3)
  function fail(cause: unknown, fallback: string) {
    const code = errorCode(cause);
    const block = deniedCode(code);
    // 권한 거절은 상세를 닫았어도 상위 화면에서 처리해 데이터를 비운다. 상세의 안내는 열려 있을 때만 바꾼다 (#750-R3, #830 리뷰)
    if (block) return onDenied(block);
    if (!mounted.current) return;
    setPending(false);
    if (code === "VALIDATION") return setError(textError);
    if (code === "CONFLICT") return setConflict(true);
    setMessage(code === "NOT_FOUND" ? notFound : fallback);
  }

  function save(change: AdminQuestionChange) {
    if (pending) return;
    setMessage("");
    let sent = change;
    // 저장 응답을 기다리는 동안 문구를 더 고쳤는지 비교하려고 보낼 때의 입력을 둔다 (#830 리뷰)
    const submitted = "text" in change ? change.text : null;
    if ("text" in change) {
      const text = normalizeQuestionInput(change.text);
      if (!text) return setError(textError);
      sent = { text };
    }
    setError("");
    setPending(true);
    source.update(loaded.id, loaded.version, sent).then((saved) => {
      // 목록 재조회는 상세를 닫았어도 한다. 필터에서 빠진 질문이 목록에 남지 않게 하기 위해서다 (#750-R2, #830 리뷰)
      onChanged();
      if (!mounted.current) return;
      setPending(false);
      setLoaded(saved);
      // 활성 전환은 입력칸을 건드리지 않는다. 문구 저장도 응답 전에 더 고친 문구는 덮지 않는다 (#830 리뷰)
      if (submitted !== null) setDraft((current) => draftAfterSave(current, submitted, saved.text));
      setConflict(false);
      setLatestShown(false);
      // 같은 값으로 저장해 버전이 그대로여도 성공으로 안내한다 (#750-R2)
      setMessage("text" in sent ? "질문 문구를 수정했어요."
        : saved.enabled ? "질문을 다시 활성화했어요." : "질문을 비활성화했어요.");
    }, (cause) => fail(cause, "일시적으로 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요."));
  }

  // 최신 원본은 상세 조회로만 다시 읽고, 입력칸은 그대로 둔다. 다시 저장하면 새로 읽은 version을 쓴다 (#750-R3)
  function loadLatest() {
    if (pending) return;
    setPending(true);
    source.get(loaded.id).then((latest) => {
      if (!mounted.current) return;
      setPending(false);
      setLoaded(latest);
      setConflict(false);
      setLatestShown(true);
    }, (cause) => fail(cause, "최신 원본을 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요."));
  }

  const simulate = source.simulateOtherEdit;
  return <>
    <h3 ref={title} tabIndex={-1}>질문 {loaded.id}</h3>
    <dl className={styles.detailList}>
      <div><dt>질문 ID</dt><dd>{loaded.id}</dd></div>
      <div><dt>모드</dt><dd>{loaded.mode}</dd></div>
      <div><dt>활성 상태</dt><dd>{loaded.enabled ? "활성" : "비활성"}</dd></div>
      <div><dt>생성 시각 (KST)</dt><dd>{loaded.createdAt}</dd></div>
      <div><dt>수정 시각 (KST)</dt><dd>{loaded.updatedAt}</dd></div>
    </dl>
    <section className={styles.reportSnapshot} aria-labelledby="admin-question-original">
      <h3 id="admin-question-original">{latestShown ? "최신 원본" : "저장된 문구"}</h3>
      <p id="admin-question-text">{loaded.text}</p>
      {latestShown && <p className={styles.muted}>{loaded.enabled ? "활성" : "비활성"} · 수정 {loaded.updatedAt} (KST)</p>}
    </section>
    {conflict && <div role="alert">
      <p className="error">다른 관리자가 먼저 이 질문을 바꿨어요. 최신 원본을 불러와 확인한 뒤 다시 저장해 주세요.</p>
      <button className={styles.control} type="button" disabled={pending} onClick={loadLatest}>최신 불러오기</button>
    </div>}
    <form className={styles.form} onSubmit={(event) => {
      event.preventDefault();
      save({ text: draft });
    }}>
      <label>수정할 문구<textarea name="text" rows={4} value={draft} onChange={(event) => {
        setDraft(event.target.value);
        setError("");
      }} aria-invalid={error ? true : undefined} aria-describedby={error ? "admin-question-edit-error" : undefined} /></label>
      {error && <p className="error" id="admin-question-edit-error" role="alert">{error}</p>}
      <div className={styles.filters}>
        <button className="button primary" type="submit" disabled={pending}>문구 저장</button>
        <button className={styles.control} type="button" disabled={pending} onClick={() => save({ enabled: !loaded.enabled })}>
          {loaded.enabled ? "비활성화" : "다시 활성화"}
        </button>
      </div>
    </form>
    {message && <p role="status">{message}</p>}
    {simulate && <p className={styles.muted}>
      <button className={styles.control} type="button" disabled={pending} onClick={() => {
        void simulate(loaded.id).then(() => {
          onChanged();
          if (!mounted.current) return;
          setMessage("예시로 다른 관리자가 이 질문을 먼저 수정했어요.");
        });
      }}>다른 관리자 변경 재현</button> 저장 충돌을 확인하는 예시 동작이에요.
    </p>}
  </>;
}
