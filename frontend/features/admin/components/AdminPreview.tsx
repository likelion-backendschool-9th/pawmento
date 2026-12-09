"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useMemo, useState } from "react";
import {
  PREVIEW_TODAY, createAdminPreview, createPreviewOverviewSource, createPreviewQuestionSource, createPreviewSuspensionSource, previewErrors,
  type PreviewReport,
} from "../utils/adminPreviewData";
import { createPreviewInquirySource } from "../utils/inquiryPreviewData";
import { createPreviewNoticeSource } from "../utils/noticePreviewData";
import { activationRange, errorPeriod, formatActivationRange } from "../utils/overviewState";
import { AdminOverview, ErrorTable } from "./AdminOverview";
import { AdminMemberPreview } from "./AdminMemberPreview";
import { AdminInquiryManager } from "./AdminInquiryManager";
import { AdminNoticeManager } from "./AdminNoticeManager";
import { AdminQuestionManager } from "./AdminQuestionManager";
import { AdminReportPreview } from "./AdminReportPreview";
import { AdminWorkspace, previewHref, previewInquiryHref, previewNoticeHref, previewQuestionHref, previewReportHref, previewSection } from "./AdminWorkspace";
import styles from "./AdminWorkspace.module.css";

type ViewState = "ready" | "empty" | "loading" | "error" | "unauthorized" | "forbidden" | "uncollected";

export function AdminPreview() {
  const search = useSearchParams();
  const router = useRouter();
  const section = previewSection(search.get("view"));
  const [data, setData] = useState(createAdminPreview);
  // 데모 신고 처리로 바뀐 예시 신고를 저장한다 (#746-R4). 출처가 렌더링마다 새로 만들어지지 않게 고정한다
  const setReports = useCallback((reports: PreviewReport[]) => setData((current) => ({ ...current, reports })), []);
  // 예시 질문은 실제 화면과 같은 출처로 넘긴다. 초기화하면 새 출처로 바꾼다 (#750 화면과 데이터 흐름)
  const [questionSource, setQuestionSource] = useState(() => createPreviewQuestionSource());
  const [inquirySource, setInquirySource] = useState(() => createPreviewInquirySource());
  const [noticeSource, setNoticeSource] = useState(() => createPreviewNoticeSource());
  // 데모 정지는 메뉴를 옮겨도 이어지고 초기화하면 처음으로 돌아간다 (#1017-S8)
  const [suspensionSource, setSuspensionSource] = useState(() => createPreviewSuspensionSource());
  const [revision, setRevision] = useState(0);
  const [viewState, setViewState] = useState<ViewState>("ready");
  const [memberQuery, setMemberQuery] = useState<string | null>(null);

  // 운영 현황도 실제 화면과 같은 출처 모양으로 넘긴다. 기간 선택과 기간 표시는 화면 안에 있다 (#752-R3)
  const overviewSource = useMemo(() => createPreviewOverviewSource(data.reports), [data.reports]);
  // 오류 상세는 운영 현황에서 고른 기간을 주소로 받는다. 메뉴로 열면 7일이다 (#855 리뷰)
  const period = errorPeriod(search.get("period"));
  const errorRange = formatActivationRange(activationRange(PREVIEW_TODAY, period));

  function reset() {
    setData(createAdminPreview());
    setQuestionSource(createPreviewQuestionSource());
    setInquirySource(createPreviewInquirySource());
    setNoticeSource(createPreviewNoticeSource());
    setSuspensionSource(createPreviewSuspensionSource());
    setRevision((value) => value + 1);
    setViewState("ready");
    setMemberQuery(null);
    if (section === "reports") router.replace(previewReportHref(), { scroll: false });
    if (section === "questions") router.replace(previewQuestionHref(), { scroll: false });
    if (section === "inquiries") router.replace(previewInquiryHref(), { scroll: false });
    if (section === "notices") router.replace(previewNoticeHref(), { scroll: false });
  }

  return <AdminWorkspace preview section={section} actions={
    <button className={styles.control} type="button" onClick={reset}>예시 데이터 초기화</button>
  }>
    <div className={styles.stateControl}>
      <label>화면 상태 <select value={viewState} onChange={(event) => setViewState(event.target.value as ViewState)}>
        <option value="ready">정상</option><option value="empty">빈 결과</option><option value="loading">조회 중</option>
        <option value="error">일시 오류</option><option value="unauthorized">로그인 필요 (401)</option>
        <option value="forbidden">권한 없음 (403)</option><option value="uncollected">수집 데이터 없음</option>
      </select></label>
    </div>
    {viewState !== "ready" ? <PreviewState state={viewState} retry={() => setViewState("ready")} />
      : <div key={revision}>
        {section === "overview" && <AdminOverview source={overviewSource} links={{
          reports: previewHref("reports"), pendingReports: previewReportHref({ status: "PENDING" }),
          reportDetail: (reportId) => previewReportHref({ status: "PENDING", reportId }),
          errors: (days) => `${previewHref("errors")}&period=${days}`,
        }} />}
        {section === "reports" && <AdminReportPreview reports={data.reports} onChange={setReports} onOpenMember={(memberId) => {
          // 데모도 회원 ID를 주소에 넣지 않고 화면 상태로 넘긴다 (#745-R5)
          setMemberQuery(memberId);
          router.push(previewHref("members"));
        }} />}
        {section === "questions" && <AdminQuestionManager source={questionSource} href={previewQuestionHref} />}
        {section === "inquiries" && <AdminInquiryManager source={inquirySource} href={previewInquiryHref} onOpenMember={(memberId) => {
          setMemberQuery(memberId);
          router.push(previewHref("members"));
        }} />}
        {section === "notices" && <AdminNoticeManager source={noticeSource} href={previewNoticeHref} />}
        {section === "members" && <AdminMemberPreview reports={data.reports} suspensions={suspensionSource} query={memberQuery} onSearch={setMemberQuery} />}
        {section === "activity" && <ActivityPreview />}
        {section === "errors" && <section className={styles.panel}><h2>등록·사진 단계별 결과</h2><p>예시 수집 기간 {errorRange} (한국 시간)</p><ErrorTable rows={previewErrors(period)} detailed /></section>}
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
