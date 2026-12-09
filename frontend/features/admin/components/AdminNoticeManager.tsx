import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApplicationError } from "@/lib/application/ApplicationError";
import type { AdminNoticeListResult, AdminNoticeRow, AdminNoticeSource } from "../types/adminNotice";
import {
  NOTICE_BODY_MAX, NOTICE_TITLE_MAX, checkNoticeDraft, noticeErrorField, noticeLength, readNoticeSearch,
} from "../utils/noticeListState";
import { PreviewPagination } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

export type NoticeHref = (target?: { page?: number; noticeId?: number }) => string;
type Denied = "UNAUTHORIZED" | "FORBIDDEN";
type ListResult = { state: "ready"; data: AdminNoticeListResult } | { state: "error" };
type FieldErrors = { title: string | null; body: string | null; form: string | null };

const notFound = "이미 지워졌거나 없는 공지예요.";
const versionConflict = "다른 관리자가 먼저 바꿨어요. 최신 공지를 불러와 주세요.";
const removeConfirm = "이 공지를 지울까요? 회원 화면에서도 바로 사라져요.";
const removed = "공지를 지웠어요.";
const noErrors: FieldErrors = { title: null, body: null, form: null };

const errorCode = (cause: unknown) => cause instanceof ApplicationError ? cause.code : "";
const deniedCode = (code: string): Denied | null => code === "UNAUTHORIZED" || code === "FORBIDDEN" ? code : null;

// 데모와 실제가 함께 쓰는 공지 관리 화면. 출처와 주소 형식만 진입점에서 받는다 (#1065-R6, 문의 관리와 같은 방식)
export function AdminNoticeManager({ source, href, loginHref }: {
  source: AdminNoticeSource;
  href: NoticeHref;
  loginHref?: string;
}) {
  const search = useSearchParams();
  const router = useRouter();
  const { page: requestedPage, noticeId: selectedId } = readNoticeSearch(search);
  // 401·403을 받으면 목록과 입력 중인 내용을 모두 내리고 안내만 남긴다 (#1065-R6)
  const [denied, setDenied] = useState<Denied | null>(null);
  const [refresh, setRefresh] = useState(0);
  const [list, setList] = useState<{ key: string; result: ListResult } | null>(null);
  // 입력 칸을 채운 공지. 한 번 고르면 목록을 다시 읽어 다른 페이지로 밀려도 입력 칸을 비우지 않는다 (#1065-S4)
  const [editing, setEditing] = useState<AdminNoticeRow | null>(null);
  // "새 공지"를 다시 누르면 빈 입력 칸으로 새로 그린다
  const [blank, setBlank] = useState(0);
  const [message, setMessage] = useState("");
  // 사용자가 페이지 이동·다른 공지·새 공지를 요청할 때마다 올린다. 주소가 바뀌기 전에 도착한 저장·삭제 응답도
  // 요청을 보낸 뒤 이 값이 바뀌었으면 선택과 주소를 바꾸지 않는다 (PR #1102 재리뷰)
  const intent = useRef(0);
  // 사용자가 페이지를 옮기거나 새 공지를 눌러 선택을 놓는 중이다. 주소가 바뀌기 전에는 이전 주소의 고른 공지가
  // 목록에 없어 보이므로, 그 주소를 정리하는 replace가 새 이동을 덮어쓰지 않게 한다 (PR #1102 재리뷰)
  const leaving = useRef(false);
  const listKey = `${requestedPage}\n${refresh}`;
  // 뒤로 가기처럼 버튼 밖에서 주소가 바뀐 것도 새 요청으로 본다
  useEffect(() => {
    intent.current += 1;
    leaving.current = false;
  }, [requestedPage, selectedId]);

  useEffect(() => {
    if (denied) return;
    let current = true;
    source.list(requestedPage).then((data) => {
      if (current) setList({ key: listKey, result: { state: "ready", data } });
    }, (cause) => {
      // 페이지를 바꾼 뒤 늦게 온 이전 요청의 결과는 버린다
      if (!current) return;
      const block = deniedCode(errorCode(cause));
      if (block) return setDenied(block);
      setList({ key: listKey, result: { state: "error" } });
    });
    return () => { current = false; };
  }, [listKey, source, denied]); // eslint-disable-line react-hooks/exhaustive-deps

  const current = list?.key === listKey ? list.result : undefined;
  const data = current?.state === "ready" ? current.data : null;
  const page = data?.page ?? requestedPage;
  const fromList = selectedId === null ? undefined : data?.items.find((item) => item.id === selectedId);
  // 목록에서 새로 고른 공지로 입력 칸을 채운다
  if (!denied && fromList && editing?.id !== selectedId) setEditing(fromList);
  const selected = selectedId !== null && editing?.id === selectedId ? editing : null;
  // 고른 공지가 지금 페이지에 없으면 입력 칸을 비운다 (#1065-R6)
  const missing = selectedId !== null && data !== null && !selected && !fromList;
  // 읽을 수 없는 notice 값은 고른 공지가 없는 것으로 본다
  const pending = selectedId !== null && !selected && !missing && current?.state !== "error";
  useEffect(() => {
    if (missing && !leaving.current) router.replace(href({ page }), { scroll: false });
  }, [missing]); // eslint-disable-line react-hooks/exhaustive-deps

  if (denied) return <section className={styles.panel} aria-labelledby="admin-notice-list">
    <h2 id="admin-notice-list">공지 목록</h2>
    {denied === "UNAUTHORIZED" ? <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div> : <p role="alert">관리자 권한이 필요해요.</p>}
  </section>;

  const reloadList = () => setRefresh((value) => value + 1);
  const moveIntent = () => { intent.current += 1; };
  const intentNow = () => intent.current;
  const block = (code: Denied) => {
    setEditing(null);
    setDenied(code);
  };
  // 등록·저장하면 목록 첫 페이지를 다시 읽는다. 저장한 공지는 입력 칸에 그대로 둔다 (#1065-R6)
  const saved = (notice: AdminNoticeRow, created: boolean) => {
    setEditing(notice);
    setMessage(created ? "공지를 등록했어요." : "공지를 고쳤어요.");
    router.push(href({ noticeId: notice.id }), { scroll: false });
    reloadList();
  };
  // 지웠거나 이미 지워진 공지는 입력 칸을 비우고 목록을 다시 읽는다
  const cleared = () => {
    setEditing(null);
    setBlank((value) => value + 1);
    setMessage(removed);
    router.push(href({ page }), { scroll: false });
    reloadList();
  };

  return <div className={styles.dashboardGrid}>
    <section className={styles.panel} aria-labelledby="admin-notice-list">
      <div className={styles.panelHeading}>
        <h2 id="admin-notice-list">공지 목록</h2>
        <button className="button primary" type="button" onClick={() => {
          moveIntent();
          leaving.current = true;
          setEditing(null);
          setBlank((value) => value + 1);
          setMessage("");
          router.push(href({ page }), { scroll: false });
        }}>새 공지</button>
      </div>
      {!current && <p role="status">공지를 불러오고 있어요…</p>}
      {current?.state === "error" && <div role="alert">
        <p>일시적으로 공지 목록을 불러오지 못했어요.</p>
        <button className="button primary" type="button" onClick={reloadList}>다시 시도</button>
      </div>}
      {data && (data.items.length ? <div className={styles.tableWrap}><table aria-labelledby="admin-notice-list">
        <thead><tr>{["제목", "작성 시각", "수정 시각"].map((label) => <th key={label} scope="col"
          className={label === "제목" ? undefined : styles.nowrap}>{label}</th>)}</tr></thead>
        <tbody>{data.items.map((item) => <tr key={item.id}>
          <td><Link href={href({ page, noticeId: item.id })} scroll={false} onNavigate={() => {
            // 새 탭으로 열면(Cmd/Ctrl+클릭) 이 탭은 옮기지 않으므로, 이 탭에서 다른 공지로 옮길 때만 올린다
            if (item.id !== selectedId) moveIntent();
            setMessage("");
          }}
            aria-current={item.id === selectedId ? "true" : undefined}>{item.title}</Link></td>
          <td className={styles.nowrap}>{item.createdAt}</td>
          <td className={styles.nowrap}>{item.updatedAt ?? "—"}</td>
        </tr>)}</tbody>
      </table></div> : <p role="status">아직 공지가 없어요.</p>)}
      {data && <p className={styles.muted}>시각은 한국 시간이에요.</p>}
      {data && <PreviewPagination page={data.page} pageCount={data.pageCount} label="공지 목록 페이지"
        onChange={(next) => {
          // 사용자가 페이지를 옮기면 고른 공지를 놓는다. 같은 페이지를 다시 읽어 밀린 공지는 그대로 둔다 (#1065-R6)
          moveIntent();
          leaving.current = true;
          setEditing(null);
          setMessage("");
          router.push(href({ page: next }), { scroll: false });
        }} />}
    </section>
    <section className={styles.panel} aria-labelledby="admin-notice-editor">
      <div className={styles.panelHeading}>
        <h2 id="admin-notice-editor">{selected ? "공지 고치기" : "새 공지"}</h2>
      </div>
      {pending ? <p role="status">공지를 불러오고 있어요…</p>
        : <NoticeEditor key={selected ? `notice-${selected.id}` : `blank-${blank}`} notice={selected} source={source}
          intentNow={intentNow}
          onDenied={block} onSaved={saved} onCleared={cleared} onMessage={setMessage} onListChanged={reloadList} />}
      {message && <p role="status">{message}</p>}
    </section>
  </div>;
}

// 화면이 사라진 뒤 도착한 응답은 반영하지 않는다
function useMounted() {
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  return mounted;
}

function remaining(input: string, max: number) {
  const left = max - noticeLength(input);
  return left >= 0 ? `${left.toLocaleString("ko-KR")}자 남음` : `${(-left).toLocaleString("ko-KR")}자 넘음`;
}

function NoticeEditor({ notice, source, intentNow, onDenied, onSaved, onCleared, onMessage, onListChanged }: {
  notice: AdminNoticeRow | null;
  source: AdminNoticeSource;
  intentNow: () => number;
  onDenied: (code: Denied) => void;
  onSaved: (notice: AdminNoticeRow, created: boolean) => void;
  onCleared: () => void;
  onMessage: (message: string) => void;
  onListChanged: () => void;
}) {
  const mounted = useMounted();
  // 입력 칸을 채운 원본. 저장·삭제할 때 이 version을 보내고, 최신 불러오기 뒤에는 새로 읽은 version을 쓴다 (#1065-R6)
  const [loaded, setLoaded] = useState(notice);
  const [title, setTitle] = useState(notice?.title ?? "");
  const [body, setBody] = useState(notice?.body ?? "");
  const [errors, setErrors] = useState<FieldErrors>(noErrors);
  const [conflict, setConflict] = useState(false);
  const [latestShown, setLatestShown] = useState(false);
  const [busy, setBusy] = useState(false);

  // 실패한 변경은 자동으로 다시 보내지 않는다. 입력은 그대로 두고 오류 종류에 맞게 안내만 바꾼다 (#1065-R6)
  // started는 요청을 보낼 때의 이동 값이다. 그사이 다른 공지·새 공지·다른 페이지를 요청했으면 공용 안내를 쓰지 않는다
  function fail(cause: unknown, fallback: string, started: number) {
    const code = errorCode(cause);
    const block = deniedCode(code);
    if (block) return onDenied(block);
    // 404면 목록은 늘 다시 읽고, 안내는 요청 당시의 선택이 그대로일 때만 보인다 (PR #1102 재리뷰)
    if (code === "NOT_FOUND") {
      if (mounted.current && intentNow() === started) onMessage(notFound);
      if (mounted.current) setBusy(false);
      return onListChanged();
    }
    if (!mounted.current) return;
    setBusy(false);
    if (code === "VALIDATION") {
      const text = cause instanceof ApplicationError && cause.message ? cause.message : fallback;
      const field = noticeErrorField(text);
      return setErrors({ ...noErrors, [field ?? "form"]: text });
    }
    if (code === "CONFLICT") return setConflict(true);
    setErrors({ ...noErrors, form: fallback });
  }

  function save() {
    if (busy) return;
    onMessage("");
    const checked = checkNoticeDraft({ title, body });
    if (!checked.ok) return setErrors({ title: checked.title, body: checked.body, form: null });
    setErrors(noErrors);
    setBusy(true);
    const started = intentNow();
    const request = loaded ? source.edit(loaded.id, loaded.version, checked.draft) : source.write(checked.draft);
    request.then((result) => {
      // 그사이 다른 공지·새 공지·다른 페이지를 요청했으면(주소가 아직 바뀌기 전이어도) 목록만 다시 읽고
      // 지금 고른 공지와 주소는 그대로 둔다
      if (!mounted.current) return onListChanged();
      setBusy(false);
      if (intentNow() !== started) return onListChanged();
      setLoaded(result);
      setTitle(result.title);
      setBody(result.body);
      setConflict(false);
      setLatestShown(false);
      onSaved(result, loaded === null);
    }, (cause) => fail(cause, "일시적으로 공지를 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.", started));
  }

  function remove() {
    if (busy || !loaded || !window.confirm(removeConfirm)) return;
    onMessage("");
    setBusy(true);
    const started = intentNow();
    // 그사이 다른 공지·새 공지·다른 페이지를 요청했으면 목록만 다시 읽고 지금 고른 공지와 주소는 바꾸지 않는다
    const done = () => {
      if (mounted.current) setBusy(false);
      return mounted.current && intentNow() === started ? onCleared() : onListChanged();
    };
    source.remove(loaded.id, loaded.version).then(done, (cause) => {
      // 이미 지워진 공지는 지운 것과 같게 안내하고 목록을 다시 읽는다 (#1065-R6)
      if (errorCode(cause) === "NOT_FOUND") return done();
      fail(cause, "일시적으로 공지를 지우지 못했어요. 잠시 뒤 다시 시도해 주세요.", started);
    });
  }

  // 최신 공지는 ID로 한 건 조회해 입력 칸과 따로 보인다. 지금 페이지 목록에서 찾지 않는다 (#1065-R6·S4)
  function loadLatest() {
    if (busy || !loaded) return;
    setBusy(true);
    const started = intentNow();
    source.get(loaded.id).then((latest) => {
      if (!mounted.current) return;
      setBusy(false);
      setLoaded(latest);
      setConflict(false);
      setLatestShown(true);
    }, (cause) => fail(cause, "최신 공지를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.", started));
  }

  const simulate = source.simulateOtherEdit;
  return <>
    {loaded && <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
      <div><dt>공지 ID</dt><dd>{loaded.id}</dd></div>
      <div><dt>작성 시각 (KST)</dt><dd>{loaded.createdAt} · 관리자 ID {loaded.createdBy}</dd></div>
      {loaded.updatedAt && <div><dt>수정 시각 (KST)</dt><dd>{loaded.updatedAt} · 관리자 ID {loaded.updatedBy}</dd></div>}
    </dl>}
    {latestShown && loaded && <section className={styles.reportSnapshot} aria-labelledby="admin-notice-latest">
      <h3 id="admin-notice-latest">최신 공지</h3>
      <p><strong>{loaded.title}</strong></p>
      <p>{loaded.body}</p>
      <p className={styles.muted}>다시 저장하거나 지우면 이 최신 공지를 기준으로 처리해요.</p>
    </section>}
    {conflict && <div role="alert">
      <p className="error">{versionConflict}</p>
      <button className={styles.control} type="button" disabled={busy} onClick={loadLatest}>최신 불러오기</button>
    </div>}
    <form className={styles.form} onSubmit={(event) => {
      event.preventDefault();
      save();
    }}>
      {/* 저장·삭제 응답이 입력 칸을 덮어쓰므로 처리 중에는 고칠 수 없게 둔다 */}
      <label>제목<input name="title" value={title} readOnly={busy} onChange={(event) => {
        setTitle(event.target.value);
        setErrors((current) => ({ ...current, title: null, form: null }));
      }} aria-invalid={errors.title ? true : undefined}
      aria-describedby={errors.title ? "admin-notice-title-error" : "admin-notice-title-count"} /></label>
      <p className={styles.muted} id="admin-notice-title-count">{remaining(title, NOTICE_TITLE_MAX)}</p>
      {errors.title && <p className="error" id="admin-notice-title-error" role="alert">{errors.title}</p>}
      <label>내용<textarea name="body" rows={10} value={body} readOnly={busy} onChange={(event) => {
        setBody(event.target.value);
        setErrors((current) => ({ ...current, body: null, form: null }));
      }} aria-invalid={errors.body ? true : undefined}
      aria-describedby={errors.body ? "admin-notice-body-error" : "admin-notice-body-count"} /></label>
      <p className={styles.muted} id="admin-notice-body-count">{remaining(body, NOTICE_BODY_MAX)}</p>
      {errors.body && <p className="error" id="admin-notice-body-error" role="alert">{errors.body}</p>}
      {errors.form && <p className="error" role="alert">{errors.form}</p>}
      <div className={styles.filters}>
        <button className="button primary" type="submit" disabled={busy}>{loaded ? "저장" : "등록"}</button>
        {loaded && <button className={styles.control} type="button" disabled={busy} onClick={remove}>삭제</button>}
      </div>
    </form>
    {simulate && loaded && <p className={styles.muted}>
      <button className={styles.control} type="button" disabled={busy} onClick={() => {
        void simulate(loaded.id).then(() => {
          onListChanged();
          onMessage("예시로 다른 관리자가 이 공지를 먼저 고쳤어요.");
        }, () => onMessage(notFound));
      }}>다른 관리자 변경 재현</button> 저장 충돌을 확인하는 예시 동작이에요.
    </p>}
  </>;
}
