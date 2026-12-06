import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import {
  applyOtherAdminQuestionEdit, createPreviewQuestion, getPreviewQuestionPage, parseQuestionSearch, questionModeFilters,
  questionStatusFilters, updatePreviewQuestion, type PreviewQuestion, type QuestionListFilter, type QuestionMode,
} from "../utils/adminPreviewData";
import { PreviewPagination, previewQuestionHref } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ChangeQuestions = (questions: PreviewQuestion[]) => void;

const textError = "질문 문구를 앞뒤 공백을 빼고 1~300자로 입력해 주세요.";

function readFilter(search: URLSearchParams): QuestionListFilter {
  const q = parseQuestionSearch(search.get("q") ?? "");
  return {
    q: q.status === "valid" ? q.q : "",
    mode: questionModeFilters.find((option) => option === search.get("mode")) ?? "전체",
    status: questionStatusFilters.find((option) => option === search.get("status")) ?? "전체",
  };
}

export function AdminQuestionPreview({ questions, onChange }: { questions: PreviewQuestion[]; onChange: ChangeQuestions }) {
  const search = useSearchParams();
  const router = useRouter();
  const filter = readFilter(search);
  const { page, pageCount, items } = getPreviewQuestionPage(questions, filter, Number(search.get("page")));
  const selectedParam = search.get("question");
  const creating = selectedParam === "new";
  const selected = questions.find(({ id }) => String(id) === selectedParam);
  const [createdId, setCreatedId] = useState<number | null>(null);
  const href = (questionId?: number | "new") => previewQuestionHref({ filter, page, questionId });

  return <div className={selectedParam ? styles.dashboardGrid : undefined}>
    <section className={styles.panel} aria-labelledby="admin-question-list">
      <div className={styles.panelHeading}>
        <h2 id="admin-question-list">질문 목록</h2>
        <Link href={href("new")} scroll={false}>새 질문 등록</Link>
      </div>
      <QuestionSearchForm key={search.toString()} filter={filter}
        onSearch={(next) => router.push(previewQuestionHref({ filter: next, questionId: creating ? "new" : selected?.id }), { scroll: false })} />
      {items.length ? <div className={styles.tableWrap}><table aria-labelledby="admin-question-list">
        <thead><tr>{["ID", "모드", "문구", "상태", "수정 시각"].map((label) => <th key={label} scope="col" className={label === "문구" ? undefined : styles.nowrap}>{label}</th>)}</tr></thead>
        <tbody>{items.map((item) => <tr key={item.id}>
          <th scope="row">{item.id}</th>
          <td className={styles.nowrap}>{item.mode}</td>
          <td><Link href={href(item.id)} scroll={false}
            aria-current={item.id === selected?.id ? "true" : undefined}>{item.text}</Link></td>
          <td><span className={styles.badge}>{item.enabled ? "활성" : "비활성"}</span></td>
          <td>{item.updatedAt}</td>
        </tr>)}</tbody>
      </table></div> : <p role="status">조건에 맞는 질문이 없어요.</p>}
      <PreviewPagination page={page} pageCount={pageCount} label="질문 목록 페이지"
        onChange={(next) => router.push(previewQuestionHref({ filter, page: next, questionId: creating ? "new" : selected?.id }), { scroll: false })} />
    </section>
    {selectedParam && <section className={styles.panel} aria-labelledby="admin-question-detail">
      <div className={styles.panelHeading}>
        <h2 id="admin-question-detail">{creating ? "질문 등록" : "질문 상세"}</h2>
        <Link href={href()} scroll={false}>질문 목록으로</Link>
      </div>
      {creating ? <QuestionCreateForm questions={questions} onCreated={(question, next) => {
        onChange(next);
        setCreatedId(question.id);
        router.push(href(question.id), { scroll: false });
      }} /> : selected ? <QuestionDetail key={selected.id} question={selected} questions={questions} onChange={onChange}
        initialMessage={createdId === selected.id ? "질문을 등록했어요." : ""} onInitialMessageShown={() => setCreatedId(null)} /> : <p>해당 질문을 찾을 수 없어요.</p>}
    </section>}
  </div>;
}

// 목록 주소가 바뀔 때마다 다시 만들어 이전 검색어 오류가 다른 목록에 남지 않게 한다.
function QuestionSearchForm({ filter, onSearch }: { filter: QuestionListFilter; onSearch: (filter: QuestionListFilter) => void }) {
  const [error, setError] = useState("");
  return <>
    <form className={styles.filters} onSubmit={(event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      const q = parseQuestionSearch(String(form.get("q") ?? ""));
      if (q.status === "invalid") {
        setError("검색어는 앞뒤 공백을 빼고 300자까지 입력할 수 있어요.");
        return;
      }
      setError("");
      onSearch(readFilter(new URLSearchParams({ q: q.q, mode: String(form.get("mode")), status: String(form.get("status")) })));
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

function QuestionCreateForm({ questions, onCreated }: {
  questions: PreviewQuestion[];
  onCreated: (question: PreviewQuestion, questions: PreviewQuestion[]) => void;
}) {
  const [error, setError] = useState("");
  return <form className={styles.form} onSubmit={(event) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const mode: QuestionMode = form.get("mode") === "정원" ? "정원" : "일상";
    const result = createPreviewQuestion(questions, mode, String(form.get("text") ?? ""));
    if (result.status === "invalid") {
      setError(textError);
      return;
    }
    onCreated(result.question, result.questions);
  }}>
    <label>질문 모드<select name="mode"><option>일상</option><option>정원</option></select></label>
    <label>질문 문구<textarea name="text" rows={4} onChange={() => setError("")}
      aria-invalid={error ? true : undefined} aria-describedby={error ? "admin-question-create-error" : undefined} /></label>
    {error && <p className="error" id="admin-question-create-error" role="alert">{error}</p>}
    <button className="button primary" type="submit">질문 등록</button>
  </form>;
}

function QuestionDetail({ question, questions, onChange, initialMessage, onInitialMessageShown }: {
  question: PreviewQuestion;
  questions: PreviewQuestion[];
  onChange: ChangeQuestions;
  initialMessage: string;
  onInitialMessageShown: () => void;
}) {
  const title = useRef<HTMLHeadingElement>(null);
  // 상세가 읽은 원본. 저장할 때 이 버전을 보내고, 최신 불러오기 전에는 다른 관리자의 변경을 반영하지 않는다.
  const [loaded, setLoaded] = useState(question);
  const [draft, setDraft] = useState(question.text);
  const [conflict, setConflict] = useState(false);
  const [latestShown, setLatestShown] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState(initialMessage);
  useEffect(() => {
    title.current?.focus();
    // 등록 안내는 처음 연 상세에서 한 번만 보여 준다.
    if (initialMessage) onInitialMessageShown();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  function save(change: { text: string } | { enabled: boolean }) {
    const result = updatePreviewQuestion(questions, loaded.id, loaded.version, change);
    setMessage("");
    if (result.status === "invalid") return setError(textError);
    setError("");
    if (result.status === "missing") return setMessage("해당 질문을 찾을 수 없어요.");
    if (result.status === "conflict") return setConflict(true);
    onChange(result.questions);
    setLoaded(result.question);
    // 활성 전환은 입력칸을 건드리지 않는다. 운영자가 고쳐 둔 문구를 지우지 않기 위해서다.
    if ("text" in change) setDraft(result.question.text);
    setConflict(false);
    setLatestShown(false);
    setMessage("text" in change ? "질문 문구를 수정했어요."
      : result.question.enabled ? "질문을 다시 활성화했어요." : "질문을 비활성화했어요.");
  }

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
      <button className={styles.control} type="button" onClick={() => {
        setLoaded(question);
        setConflict(false);
        setLatestShown(true);
      }}>최신 불러오기</button>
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
        <button className="button primary" type="submit">문구 저장</button>
        <button className={styles.control} type="button" onClick={() => save({ enabled: !loaded.enabled })}>
          {loaded.enabled ? "비활성화" : "다시 활성화"}
        </button>
      </div>
    </form>
    {message && <p role="status">{message}</p>}
    <p className={styles.muted}>
      <button className={styles.control} type="button" onClick={() => {
        onChange(applyOtherAdminQuestionEdit(questions, loaded.id));
        setMessage("예시로 다른 관리자가 이 질문을 먼저 수정했어요.");
      }}>다른 관리자 변경 재현</button> 저장 충돌을 확인하는 예시 동작이에요.
    </p>
  </>;
}
