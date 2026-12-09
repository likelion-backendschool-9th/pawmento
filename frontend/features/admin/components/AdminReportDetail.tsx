import Image from "next/image";
import Link from "next/link";
import { useEffect, useReducer, useRef, useState, type ReactNode } from "react";
import { REPORT_REASON_LABELS } from "@/features/report/api/reportApi";
import type {
  AdminReportDetailItem, AdminReportDetailSource, AdminReportSamePending, AdminReportSnapshotImage,
} from "../types/adminReport";
import {
  REPORT_NOTE_ERROR, isDecided, reportBundleDoneMessage, reportDecideFailure, reportDecision,
} from "../utils/reportDecideState";
import {
  reportCategoryLabel, reportDetailFailure, reportSnapshotImageSlots, reportTargetNotices, type ReportDetailFailure,
} from "../utils/reportDetailState";
import {
  formatReportTime, reportListLoad, reportStatusLabels, reportTargetStateLabels, type ReportListLoad, type ReportListLoadAction,
} from "../utils/reportListState";
import { AdminReportDecideForm, initialDecideInput, type ReportDecideInput } from "./AdminReportDecideForm";
import styles from "./AdminWorkspace.module.css";

type Result = { state: "ready"; detail: AdminReportDetailItem } | { state: ReportDetailFailure };

// 데모와 실제가 함께 쓰는 신고 상세. 출처와 회원 조회로 넘기는 방법은 진입점에서 받는다 (#745-R2·R3·R4·R5).
// 대기 신고면 아래에 처리 영역을 둔다 (#746-R1). 신고마다 key로 새로 그린다
export function AdminReportDetail({ source, reportId, listHref, reportHref, loginHref, onOpenMember, onDecided }: {
  source: AdminReportDetailSource;
  reportId: string;
  listHref: string;
  /** 같은 글의 다른 대기 신고 상세 주소 (#1088-R2). 없으면 신고 ID를 글자로만 보인다 */
  reportHref?: (reportId: string) => string;
  loginHref?: string;
  onOpenMember?: (memberId: string) => void;
  /** 저장이 끝나면(성공·409·응답 확인 실패) 목록을 같은 조건으로 다시 읽게 한다 (#746-R2). 다른 신고로 옮긴 뒤에도 부른다 */
  onDecided?: () => void;
}) {
  const [attempt, setAttempt] = useState(0);
  // 처리 입력은 상세를 다시 읽어도 남도록 상세 본문이 아니라 여기에 둔다 (#746-R3)
  const [input, setInput] = useState<ReportDecideInput>(initialDecideInput);
  const [saving, setSaving] = useState(false);
  // 묶어 처리한 뒤의 안내 (#1088-R4)
  const [doneMessage, setDoneMessage] = useState<string | null>(null);
  // 같은 렌더링 안의 두 번째 클릭도 막는다 (#746-S1)
  const savingNow = useRef(false);
  // 다른 신고를 열어 이 상세가 사라지면 늦은 저장 응답은 화면을 바꾸지 않는다 (#746-R3)
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  const key = String(attempt);
  const [load, dispatch] = useReducer(reportListLoad<Result>, { key: "", request: 0 } as ReportListLoad<Result>);
  if (load.key !== key) dispatch({ type: "start", key } as ReportListLoadAction<Result>);
  // 마지막으로 보낸 조회. 개발 서버의 Strict Mode가 Effect를 한 번 더 실행해도 상세 요청은 한 건만 나간다 (#745-S1).
  // 데모에서 처리해 출처가 바뀌면 같은 번호로 다시 읽는다
  const sent = useRef<{ request: number; source: AdminReportDetailSource } | null>(null);

  useEffect(() => {
    if (load.key !== key) return;
    const { request } = load;
    if (sent.current?.request === request && sent.current.source === source) return;
    sent.current = { request, source };
    // 다시 시도하면 번호가 바뀌어 이전 요청의 늦은 응답은 reducer가 버린다. 다른 신고를 열면 key로 새로 그려진다
    source.detail(reportId).then(
      (detail) => dispatch({ type: "settle", request, result: { state: "ready", detail } }),
      (cause) => dispatch({ type: "settle", request, result: { state: reportDetailFailure(cause) } }));
  }, [load.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  const result = load.key === key ? load.result : undefined;
  const reload = () => setAttempt((value) => value + 1);

  async function save(detail: AdminReportDetailItem) {
    if (savingNow.current) return;
    const decision = reportDecision(detail, input.resolution, input.note, input.bundle);
    if (!decision) {
      setInput({ ...input, message: REPORT_NOTE_ERROR, conflict: false });
      return;
    }
    savingNow.current = true;
    setSaving(true);
    setInput({ ...input, message: null, conflict: false });
    const { request } = load;
    const show = (next: Result) => dispatch({ type: "settle", request, result: next });
    try {
      const decided = await source.decide(reportId, decision);
      onDecided?.();
      if (!mounted.current) return;
      // 처리 API가 바뀐 상세를 돌려주므로 따로 다시 조회하지 않는다. 아직 대기면 결과를 확인하지 못한 것이라 다시 읽는다 (#746-R2)
      if (isDecided(decided)) {
        show({ state: "ready", detail: decided });
        setDoneMessage(reportBundleDoneMessage(decided));
      } else reload();
    } catch (cause) {
      const failure = reportDecideFailure(cause);
      if (failure.kind === "conflict" || failure.kind === "unconfirmed") onDecided?.();
      if (!mounted.current) return;
      if (failure.kind === "conflict") setInput((current) => ({ ...current, message: failure.message, conflict: true }));
      else if (failure.kind === "message") setInput((current) => ({ ...current, message: failure.message, conflict: false }));
      else if (failure.kind === "unconfirmed") reload();
      else if (failure.kind === "unauthorized") show({ state: "unauthorized" });
      else {
        // 403은 본인 신고 금지와 권한 회수가 같은 코드라 상세를 한 번 다시 읽어 가른다 (#746-R3)
        try {
          const again = await source.detail(reportId);
          if (!mounted.current) return;
          show({ state: "ready", detail: again });
          setInput((current) => ({ ...current, message: failure.message, conflict: false }));
        } catch (recheck) {
          if (mounted.current) show({ state: reportDetailFailure(recheck) });
        }
      }
    } finally {
      savingNow.current = false;
      if (mounted.current) setSaving(false);
    }
  }

  return <section className={styles.panel} aria-labelledby="admin-report-detail">
    <div className={styles.panelHeading}>
      <h2 id="admin-report-detail">신고 상세</h2>
      <Link href={listHref} scroll={false}>신고 목록으로</Link>
    </div>
    {!result && <p role="status">신고 상세를 불러오고 있어요…</p>}
    {result?.state === "missing" && <p role="status">해당 신고를 찾을 수 없어요.</p>}
    {result?.state === "error" && <div role="alert">
      <p>일시적으로 신고 상세를 불러오지 못했어요.</p>
      <button className="button primary" type="button" onClick={reload}>다시 시도</button>
    </div>}
    {result?.state === "unauthorized" && <div role="alert">
      <p>로그인한 뒤에 이용할 수 있어요.</p>
      {loginHref && <Link className="button primary" href={loginHref}>로그인</Link>}
    </div>}
    {result?.state === "forbidden" && <p role="alert">관리자 권한이 필요해요.</p>}
    {result?.state === "ready" && <DetailBody detail={result.detail} onOpenMember={onOpenMember}>
      {/* 처리 영역 위에 둔다. 처리 뒤 응답에도 그 사이 들어온 신고가 보인다 (#1088-R2, #1088-S6) */}
      <SamePending detail={result.detail} reportHref={reportHref} />
      {doneMessage && result.detail.status !== "PENDING" && <p role="status">{doneMessage}</p>}
      {result.detail.status === "PENDING" && <AdminReportDecideForm detail={result.detail} input={input} saving={saving}
        onChange={setInput} onSubmit={() => { void save(result.detail); }} onReload={() => {
          // 409 뒤 ‘최신 불러오기’. 다시 읽은 신고가 대기면 입력이 남고 새 version으로 저장한다 (#746-R3).
          // 묶을 신고는 새 상세로 바뀌므로 체크는 끈다 (#1088-R4)
          setInput((current) => ({ ...current, message: null, conflict: false, bundle: false }));
          reload();
        }} />}
    </DetailBody>}
  </section>;
}

function DetailBody({ detail, onOpenMember, children }: {
  detail: AdminReportDetailItem;
  onOpenMember?: (memberId: string) => void;
  /** 대기 신고의 처리 영역 (#746-R1) */
  children?: ReactNode;
}) {
  const title = useRef<HTMLHeadingElement>(null);
  const processedHeading = useRef<HTMLHeadingElement>(null);
  const wasProcessed = useRef(detail.processedAt !== null);
  const { snapshot } = detail;
  const headline = detail.snapshotExpired ? "보관 기간이 지난 신고" : snapshot?.title ?? "제목 없음";

  // 상세가 열리면 제목에 초점을 옮긴다. 데모와 같다 (#745-R1)
  useEffect(() => { title.current?.focus(); }, []);
  // 보고 있는 동안 처리되면 처리 정보로 초점을 옮긴다. 처리 저장 뒤 흐름이다 (#746-R2)
  useEffect(() => {
    if (detail.processedAt === null || wasProcessed.current) return;
    wasProcessed.current = true;
    processedHeading.current?.focus();
  }, [detail.processedAt]);

  const member = (label: string, memberId: string) => <div><dt>{label} 회원 ID</dt><dd>
    {memberId}{onOpenMember && <> <button type="button" className={styles.control} aria-label={`${label} 회원 ${memberId} 보기`}
      onClick={() => onOpenMember(memberId)}>회원 보기</button></>}
  </dd></div>;

  return <>
    <h3 ref={title} tabIndex={-1}>{headline}</h3>
    <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
      <div><dt>신고 사유</dt><dd>{REPORT_REASON_LABELS[detail.reasonType]}</dd></div>
      <div><dt>접수 시각 (KST)</dt><dd>{formatReportTime(detail.createdAt)}</dd></div>
      <div><dt>신고 상태</dt><dd>{reportStatusLabels[detail.status]}</dd></div>
      {member("신고자", detail.reporterId)}
      {member("작성자", detail.authorId)}
    </dl>
    <div className={styles.reportSnapshot}>
      <h3>접수 당시 글</h3>
      {/* 만료 여부는 스냅샷이 비었는지가 아니라 snapshotExpired로 판단한다 (#745-R2) */}
      {detail.snapshotExpired || !snapshot ? <p>보관 기간이 지나 접수 당시 원문을 볼 수 없어요.</p> : <>
        <strong>{snapshot.title ?? "제목 없음"}</strong>
        {snapshot.body !== null && <p>{snapshot.body}</p>}
        {/* 이미지가 없으면 영역을 보이지 않는다 (#865-R3) */}
        {snapshot.images.length > 0 && <SnapshotImages images={snapshot.images} />}
        <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
          {snapshot.categoryCode !== null && <div><dt>카테고리</dt><dd>{reportCategoryLabel(snapshot.categoryCode)}</dd></div>}
          <div><dt>접수 당시 글 버전</dt><dd>{snapshot.targetVersion}</dd></div>
        </dl>
      </>}
    </div>
    {/* 사유 상세는 사유 유형과 관계없이 값이 있으면 보인다 (#745-R2). 긴 설명도 잘리지 않게 접수 당시 글 아래 넓은 칸에 둔다 */}
    {detail.reasonDetail !== null && <div className={styles.reportReason}>
      <h3>사유 상세</h3>
      <p>{detail.reasonDetail}</p>
    </div>}
    <div>
      <h3>현재 글</h3>
      <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
        <div><dt>대상 상태</dt><dd>{reportTargetStateLabels[detail.targetState]}</dd></div>
        {detail.targetVersion !== null && <div><dt>현재 글 버전</dt><dd>{detail.targetVersion}</dd></div>}
      </dl>
      {reportTargetNotices(detail).map((notice) => <p key={notice}>{notice}</p>)}
    </div>
    {/* 처리 정보는 processedAt이 있을 때만 보인다 (#745-R2) */}
    {detail.processedAt !== null && <div>
      <h3 ref={processedHeading} tabIndex={-1}>처리 정보</h3>
      <dl className={`${styles.detailList} ${styles.reportDetailList}`}>
        <div><dt>처리한 관리자 ID</dt><dd>{detail.processedBy}</dd></div>
        <div><dt>처리 시각 (KST)</dt><dd>{formatReportTime(detail.processedAt)}</dd></div>
        <div><dt>처리 메모</dt><dd>{detail.resolutionNote}</dd></div>
      </dl>
    </div>}
    {children}
  </>;
}

// 같은 글의 다른 대기 신고 표 (#1088-R2). 0건이거나 응답에 없으면 두지 않는다
function SamePending({ detail, reportHref }: { detail: AdminReportDetailItem; reportHref?: (reportId: string) => string }) {
  const items: AdminReportSamePending[] = detail.samePending ?? [];
  if (items.length === 0) return null;
  return <div>
    <h3 id="admin-report-same-pending">같은 글의 다른 대기 신고 {items.length}건</h3>
    <div className={styles.tableWrap}><table className={styles.reportTable} aria-labelledby="admin-report-same-pending">
      <thead><tr>{["신고 ID", "사유", "접수 시각 (KST)"].map((label) => <th key={label} scope="col">{label}</th>)}</tr></thead>
      <tbody>{items.map((item) => <tr key={item.reportId}>
        <th scope="row">{reportHref ? <Link href={reportHref(item.reportId)} scroll={false}>{item.reportId}</Link> : item.reportId}
          {(!item.sameVersion || item.mine) && <span className={styles.sameBadges}>
            {!item.sameVersion && <span className={styles.badge}>다른 버전</span>}
            {item.mine && <span className={styles.badge}>내가 신고함</span>}
          </span>}</th>
        <td>{REPORT_REASON_LABELS[item.reasonType]}</td>
        <td className={styles.nowrap}>{formatReportTime(item.createdAt)}</td>
      </tr>)}</tbody>
    </table></div>
    {detail.samePendingMore && <p className={styles.muted}>50건까지 보여요. 나머지는 이 처리 뒤에 다시 열어 처리해 주세요.</p>}
  </div>;
}

// 신고 당시 이미지 (#865-R3). 썸네일을 누르면 원본이 새 탭에서 열린다. 썸네일을 불러오지 못한 자리는 안내를 보이되
// 원본은 /content에서 따로 읽히므로 같은 자리의 링크로 그대로 연다 (#865 가정, PR #1038 리뷰)
function SnapshotImages({ images }: { images: AdminReportSnapshotImage[] }) {
  const [failed, setFailed] = useState<ReadonlySet<string>>(() => new Set());
  const fail = (url: string) => setFailed((current) => new Set(current).add(url));
  return <ul className={styles.reportImages} aria-label="신고 당시 이미지">
    {reportSnapshotImageSlots(images, failed).map((slot) => <li key={slot.key}>
      {slot.thumbnailUrl !== null
        ? <a href={slot.contentUrl} target="_blank" rel="noopener noreferrer" className={styles.reportImage}>
          {/* 인증 파일이라 서버가 준 경로를 브라우저의 이미지 요청에 그대로 쓴다 */}
          <Image src={slot.thumbnailUrl} alt={slot.alt} width={96} height={96} unoptimized
            onError={() => fail(slot.thumbnailUrl!)} />
        </a>
        : <a href={slot.contentUrl} target="_blank" rel="noopener noreferrer"
          className={`${styles.reportImage} ${styles.reportImageUnavailable}`}
          aria-label={`${slot.alt}: 이미지를 볼 수 없어요. 원본 열기`}>
          이미지를 볼 수 없어요<span>원본 열기</span>
        </a>}
    </li>)}
  </ul>;
}
