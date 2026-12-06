"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { Icon } from "@/components/Icon";
import { createAdminPreview, previewErrors, resolvePreviewReport, type PreviewQuestion, type PreviewReport, type ReportStatus } from "../utils/adminPreviewData";
import { AdminOverview, ErrorTable, ReportTable } from "./AdminOverview";
import { AdminWorkspace, previewHref, previewSection } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ViewState = "ready" | "empty" | "loading" | "error" | "unauthorized" | "forbidden" | "uncollected";

export function AdminPreview() {
  const search = useSearchParams();
  const section = previewSection(search.get("view"));
  const [data, setData] = useState(createAdminPreview);
  const [revision, setRevision] = useState(0);
  const [viewState, setViewState] = useState<ViewState>("ready");
  const [period, setPeriod] = useState<7 | 30>(7);

  const dateRange = `2026.${period === 7 ? "11.29" : "11.06"}–12.05`;

  function reset() {
    setData(createAdminPreview());
    setRevision((value) => value + 1);
    setViewState("ready");
    setPeriod(7);
  }

  return <AdminWorkspace preview section={section} actions={
    <button className={styles.control} type="button" onClick={reset}>예시 데이터 초기화</button>
  } controls={section === "overview" && <div className={styles.period}>
    <span><Icon name="calendar" size={16} /> {dateRange}</span>
    <div role="group" aria-label="조회 기간">
      {([7, 30] as const).map((days) => <button key={days} type="button" aria-pressed={period === days}
        onClick={() => setPeriod(days)}>{days}일</button>)}
    </div>
  </div>}>
    <div className={styles.stateControl}>
      <label>화면 상태 <select value={viewState} onChange={(event) => setViewState(event.target.value as ViewState)}>
        <option value="ready">정상</option><option value="empty">빈 결과</option><option value="loading">조회 중</option>
        <option value="error">일시 오류</option><option value="unauthorized">로그인 필요 (401)</option>
        <option value="forbidden">권한 없음 (403)</option><option value="uncollected">수집 데이터 없음</option>
      </select></label>
    </div>
    {viewState !== "ready" ? <PreviewState state={viewState} retry={() => setViewState("ready")} />
      : <div key={revision}>
        {section === "overview" && <AdminOverview reports={data.reports} period={period} />}
        {section === "reports" && <ReportPreview reports={data.reports} selectedId={search.get("report")} resolve={(id, status, memo) => {
          setData((current) => ({ ...current, reports: resolvePreviewReport(current.reports, id, status, memo) }));
        }} />}
        {section === "questions" && <QuestionPreview questions={data.questions} save={(question) => setData((current) => ({
          ...current, questions: current.questions.some(({ id }) => id === question.id)
            ? current.questions.map((item) => item.id === question.id ? question : item)
            : [...current.questions, question],
        }))} />}
        {section === "members" && <MemberPreview reports={data.reports} />}
        {section === "activity" && <ActivityPreview />}
        {section === "errors" && <section className={styles.panel}><h2>등록·사진 단계별 결과</h2><p>예시 수집 기간 {dateRange} (한국 시간)</p><ErrorTable rows={previewErrors(period)} detailed /></section>}
        {section === "ai-postcards" && <PostcardPreview />}
      </div>}
  </AdminWorkspace>;
}

function PreviewState({ state, retry }: { state: Exclude<ViewState, "ready">; retry: () => void }) {
  const messages = {
    empty: "조건에 맞는 결과가 없어요.",
    loading: "데이터를 불러오고 있어요…",
    error: "일시적으로 조회하지 못했어요.",
    unauthorized: "로그인한 뒤에 이용할 수 있어요.",
    forbidden: "관리자 권한이 필요해요.",
    uncollected: "이 기간에 수집된 데이터가 없어요.",
  };
  return <section className={styles.panel}>
    <p role={state === "error" || state === "forbidden" ? "alert" : "status"}>{messages[state]}</p>
    {state === "error" && <button className="button primary" type="button" onClick={retry}>다시 시도</button>}
  </section>;
}

function ReportPreview({ reports, selectedId, resolve }: {
  reports: PreviewReport[];
  selectedId: string | null;
  resolve: (id: string, status: "처리 완료" | "기각", memo: string) => void;
}) {
  const [filter, setFilter] = useState<ReportStatus | "전체">("전체");
  const selected = selectedId && reports.find(({ id }) => id === selectedId);

  return <div className={styles.dashboardGrid}>
    <section className={styles.panel}>
      <div className={styles.panelHeading}><h2>접수된 신고</h2>
        <label>상태 <select value={filter} onChange={(event) => setFilter(event.target.value as typeof filter)}>
          <option>전체</option><option>대기</option><option>처리 완료</option><option>기각</option>
        </select></label>
      </div>
      <ReportTable reports={reports.filter((report) => filter === "전체" || report.status === filter)} details />
    </section>
    {selectedId && <section className={styles.panel}>
      <div className={styles.panelHeading}><h2>신고 상세</h2><Link href={previewHref("reports")}>닫기</Link></div>
      {selected ? <div key={selected.id}>
        <h3>{selected.title}</h3>
        <p>{selected.reason} · {selected.received} · {selected.status}</p>
        <p>{selected.expired ? "접수 당시 내용의 보관 기간이 지났어요." : "접수 시 저장된 예시 게시글입니다."}</p>
        {selected.status === "대기" ? <form className={styles.form} onSubmit={(event) => {
          event.preventDefault();
          const form = new FormData(event.currentTarget);
          const memo = String(form.get("memo") ?? "").trim();
          if (memo) resolve(selected.id, form.get("status") === "기각" ? "기각" : "처리 완료", memo);
        }}>
          <label>처리 결과<select name="status"><option value="처리 완료">게시글 숨김</option><option>기각</option></select></label>
          <label>처리 사유<textarea name="memo" required maxLength={300} rows={3} /></label>
          <button className="button primary" type="submit">처리 결과 저장</button>
        </form> : selected.memo && <p role="status">처리 사유 · {selected.memo}</p>}
      </div> : <p>해당 신고를 찾을 수 없어요.</p>}
    </section>}
  </div>;
}

function QuestionPreview({ questions, save }: { questions: PreviewQuestion[]; save: (input: PreviewQuestion) => void }) {
  const [query, setQuery] = useState("");
  const [mode, setMode] = useState("전체");
  const [status, setStatus] = useState("전체");
  const [selectedId, setSelectedId] = useState("");
  const [message, setMessage] = useState("");
  const selected = questions.find(({ id }) => id === selectedId);
  const visible = questions.filter((item) => item.text.includes(query.trim())
    && (mode === "전체" || item.mode === mode)
    && (status === "전체" || item.enabled === (status === "활성")));

  return <div className={styles.dashboardGrid}>
    <section className={styles.panel}>
      <h2>질문 목록</h2>
      <div className={styles.filters}>
        <label>문구 <input type="search" value={query} onChange={(event) => setQuery(event.target.value)} /></label>
        <label>모드 <select value={mode} onChange={(event) => setMode(event.target.value)}><option>전체</option><option>일상</option><option>정원</option></select></label>
        <label>상태 <select value={status} onChange={(event) => setStatus(event.target.value)}><option>전체</option><option>활성</option><option>비활성</option></select></label>
      </div>
      {visible.length ? <ul className={styles.questionList}>{visible.map((item) => <li key={item.id}>
        <div><strong>{item.text}</strong><small>{item.mode} · {item.enabled ? "활성" : "비활성"}</small></div>
        <button className={styles.control} onClick={() => setSelectedId(item.id)}>수정</button>
        <button className={styles.control} onClick={() => {
          save({ ...item, enabled: !item.enabled });
          setMessage(item.enabled ? "질문을 비활성화했어요." : "질문을 활성화했어요.");
        }}>{item.enabled ? "비활성화" : "활성화"}</button>
      </li>)}</ul> : <p>조건에 맞는 질문이 없어요.</p>}
      {message && <p role="status">{message}</p>}
    </section>
    <section className={styles.panel}>
      <div className={styles.panelHeading}><h2>{selected ? "질문 수정" : "질문 등록"}</h2>
        {selected && <button className={styles.control} onClick={() => setSelectedId("")}>새 질문</button>}
      </div>
      <form key={selected?.id ?? "new"} className={styles.form} onSubmit={(event) => {
        event.preventDefault();
        const form = new FormData(event.currentTarget);
        const text = String(form.get("text") ?? "").trim();
        if (!text) return;
        save({ id: selected?.id ?? `질문-${questions.length + 1}`, text,
          mode: form.get("mode") === "정원" ? "정원" : "일상", enabled: selected?.enabled ?? true });
        setMessage(selected ? "질문 문구를 수정했어요." : "질문을 등록했어요.");
        event.currentTarget.reset();
        setSelectedId("");
      }}>
        <label>질문 모드<select defaultValue={selected?.mode} name="mode"><option>일상</option><option>정원</option></select></label>
        <label>질문 문구<textarea defaultValue={selected?.text} name="text" rows={4} required maxLength={300} /></label>
        <button className="button primary">질문 저장</button>
      </form>
    </section>
  </div>;
}

function MemberPreview({ reports }: { reports: PreviewReport[] }) {
  const [searched, setSearched] = useState<string | null>(null);
  const member = searched === "예시-101" || searched === "예시회원#0101";
  return <section className={styles.panel}>
    <h2>회원 기본 조회</h2>
    <form className={styles.filters} onSubmit={(event) => {
      event.preventDefault();
      setSearched(String(new FormData(event.currentTarget).get("member") ?? "").trim());
    }}>
      <label>회원 ID 또는 닉네임#태그 <input name="member" type="search" placeholder="예시-101 또는 예시회원#0101" required /></label>
      <button className="button primary">검색</button>
    </form>
    {member ? <>
      <dl className={styles.detailList}><div><dt>회원</dt><dd>예시회원#0101</dd></div><div><dt>가입 시각</dt><dd>2026.12.01 09:10</dd></div>
        <div><dt>계정 상태</dt><dd>정상</dd></div><div><dt>소유 반려동물</dt><dd>1마리</dd></div></dl>
      <h3>관련 신고와 조치</h3><ReportTable reports={reports.slice(0, 1)} details />
    </> : searched !== null && <p role="status">일치하는 회원을 찾을 수 없어요.</p>}
  </section>;
}

function ActivityPreview() {
  const [tab, setTab] = useState("트래픽");
  return <section className={styles.panel}>
    <div className={styles.filters} role="group" aria-label="유입·활성 분석 선택">
      {["트래픽", "기능 사용", "리텐션"].map((label) => <button className={styles.control} type="button"
        key={label} aria-pressed={tab === label} onClick={() => setTab(label)}>{label}</button>)}
    </div>
    {tab === "트래픽" && <SampleTable headers={["날짜", "고유 방문자", "세션", "API 요청", "응답 시간", "오류율"]}
      rows={[["12/4", "28명", "32회", "108건", "135ms", "1.9%"], ["12/5", "31명", "38회", "124건", "128ms", "0.8%"]]} />}
    {tab === "기능 사용" && <SampleTable headers={["단계", "도달 인원", "다음 단계 진행률"]}
      rows={[["노출", "20명", "50%"], ["클릭", "10명", "80%"], ["시작", "8명", "75%"], ["완료", "6명", "—"]]} />}
    {tab === "리텐션" && <><SampleTable headers={["가입일", "D1 재방문", "D7 재방문", "평균 활성 시간", "반복 완료 회원"]}
      rows={[["11/26", "1명 / 2명 (50%)", "0명 / 2명 (0%)", "4분 20초", "1명"], ["12/4", "관찰 중", "관찰 중", "2분 10초", "0명"]]} />
      <p className={styles.muted}>활성 시간에는 백그라운드와 유휴 구간을 포함하지 않아요.</p></>}
  </section>;
}

function PostcardPreview() {
  const [tab, setTab] = useState("AI 호출");
  return <section className={styles.panel}>
    <div className={styles.filters} role="group" aria-label="AI·엽서 분석 선택">
      {["AI 호출", "엽서 이용"].map((label) => <button className={styles.control} type="button"
        key={label} aria-pressed={tab === label} onClick={() => setTab(label)}>{label}</button>)}
    </div>
    {tab === "AI 호출" ? <>
      <p>생성 요청 1건 · 실제 호출 2건 · 재시도 1건 · 성공 엽서 한 장당 USD 0.03</p>
      <SampleTable headers={["호출", "모델", "결과", "사용량", "비용", "비용 상태"]}
        rows={[["최초", "예시 이미지 모델", "실패", "미수집", "USD 0.01", "확정"],
          ["재시도", "예시 이미지 모델", "성공", "이미지 1장", "USD 0.02", "확정"]]} />
    </> : <SampleTable headers={["생성 완료", "최초 열람", "재생성", "활용 기록"]}
      rows={[["1건 / 1건 (100%)", "1건 / 1건 (100%)", "0건 / 1건 (0%)", "일기 1건·질문 답변 1건"]]} />}
  </section>;
}

function SampleTable({ headers, rows }: { headers: string[]; rows: string[][] }) {
  return <div className={styles.tableWrap}><table>
    <thead><tr>{headers.map((header) => <th key={header} scope="col">{header}</th>)}</tr></thead>
    <tbody>{rows.map(([label, ...values]) => <tr key={label}><th scope="row">{label}</th>
      {values.map((value, index) => <td key={headers[index + 1]}>{value}</td>)}</tr>)}</tbody>
  </table></div>;
}
