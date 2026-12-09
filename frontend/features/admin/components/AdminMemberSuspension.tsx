import { useEffect, useReducer, useRef, useState } from "react";
import {
  memberSuspensionDays, type AdminMemberRow, type AdminMemberSuspension as Suspension, type AdminMemberSuspensionSource,
  type MemberSuspensionDays,
} from "../types/adminMember";
import {
  initialSuspensionLoad, isSuspendedNow, isSuspensionReason, LIFT_REASON_ERROR, SUSPEND_REASON_ERROR, SUSPENSION_MAIL_NOT_SENT,
  SUSPENSION_REASON_MAX, SUSPENSION_SAVE_ERROR, suspensionFailure, suspensionLoad, suspensionLoadFailure, suspensionMailState,
} from "../utils/memberSuspensionState";
import { formatReportTime } from "../utils/reportListState";
import styles from "./AdminWorkspace.module.css";

type Notice = { text: string; tone: "error" | "info" };

// 찾은 회원의 이용 정지 영역 (#1017-R5). 데모와 실제가 함께 쓰고 출처만 진입점에서 받는다.
// 쓰는 쪽이 조회마다 key를 바꾸므로 다른 회원을 찾으면 새로 그려지고, 앞 회원의 늦은 응답은 화면을 바꾸지 않는다
export function AdminMemberSuspension({ member, source, onDenied, onActiveChange }: {
  member: AdminMemberRow;
  source: AdminMemberSuspensionSource;
  onDenied: (state: "unauthorized" | "forbidden") => void;
  /** 기본 정보의 ‘정지 중’ 표시. 이력을 읽는 동안이나 읽지 못했으면 false다 */
  onActiveChange?: (suspended: boolean) => void;
}) {
  const { memberId } = member;
  const [load, dispatch] = useReducer(suspensionLoad, initialSuspensionLoad);
  const [days, setDays] = useState<MemberSuspensionDays>(7);
  const [reason, setReason] = useState("");
  const [liftReason, setLiftReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
  // 결과를 모르는 안내 메일을 그래도 보낼지 묻는 중인 정지 (#1017-R7)
  const [doubt, setDoubt] = useState<{ suspensionId: string; message: string } | null>(null);
  // 같은 렌더링 안의 두 번째 클릭도 막는다
  const savingNow = useRef(false);
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  // 마지막으로 보낸 조회 번호. 개발 서버의 Strict Mode가 Effect를 한 번 더 실행해도 요청은 한 건만 나간다
  const sent = useRef<number | null>(null);

  useEffect(() => {
    const { request } = load;
    if (sent.current === request) return;
    sent.current = request;
    source.history(memberId).then(
      (history) => dispatch({ type: "settle", request, result: { state: "ready", history } }),
      (cause) => {
        const failure = suspensionLoadFailure(cause);
        // 401·403은 관련 신고(#748-R3)처럼 회원 결과를 비우고 로그인·권한 안내로 바꾼다
        if ((failure === "unauthorized" || failure === "forbidden") && mounted.current) onDenied(failure);
        else dispatch({ type: "settle", request, result: { state: failure } });
      });
  }, [load.request, source]); // eslint-disable-line react-hooks/exhaustive-deps

  const suspended = isSuspendedNow(load);
  useEffect(() => { onActiveChange?.(suspended); }, [suspended]); // eslint-disable-line react-hooks/exhaustive-deps

  const reload = () => dispatch({ type: "reload" });

  async function save(work: () => Promise<Notice | null>) {
    if (savingNow.current) return;
    savingNow.current = true;
    setSaving(true);
    setNotice(null);
    setDoubt(null);
    try {
      const done = await work();
      if (!mounted.current) return;
      setNotice(done);
      // 정지·해제·메일 다시 보내기가 끝나면 이력을 다시 읽어 상태와 표를 바꾼다 (#1017-R5)
      reload();
    } catch (cause) {
      if (!mounted.current) return;
      const failure = suspensionFailure(cause);
      if (failure.kind === "unauthorized" || failure.kind === "forbidden") onDenied(failure.kind);
      else if (failure.kind === "missing") setNotice({ text: "회원을 찾을 수 없어요.", tone: "error" });
      else if (failure.kind === "message") setNotice({ text: failure.message, tone: "error" });
      else if (failure.kind === "conflict") {
        setNotice({ text: failure.message, tone: "error" });
        reload();
      } else if (failure.kind === "inDoubt") {
        // 결과를 모르는 메일은 바로 보내지 않고 확인을 받는다 (#1017-R7)
        const active = load.result?.state === "ready" ? load.result.history.active : null;
        if (active) setDoubt({ suspensionId: active.suspensionId, message: failure.message });
      } else setNotice({ text: SUSPENSION_SAVE_ERROR, tone: "error" });
    } finally {
      savingNow.current = false;
      if (mounted.current) setSaving(false);
    }
  }

  function suspend() {
    if (!isSuspensionReason(reason)) {
      setNotice({ text: SUSPEND_REASON_ERROR, tone: "error" });
      return;
    }
    void save(async () => {
      const result = await source.suspend({ memberId, days, reason });
      setReason("");
      return result.mailSent ? null : { text: SUSPENSION_MAIL_NOT_SENT, tone: "error" };
    });
  }

  function lift(active: Suspension) {
    if (!isSuspensionReason(liftReason)) {
      setNotice({ text: LIFT_REASON_ERROR, tone: "error" });
      return;
    }
    void save(async () => {
      await source.lift({ memberId, suspensionId: active.suspensionId, reason: liftReason });
      setLiftReason("");
      return null;
    });
  }

  function resend(suspensionId: string, resendInDoubt: boolean) {
    void save(async () => {
      const result = await source.resendNotice({ memberId, suspensionId, resendInDoubt });
      return result.mailSent ? { text: "안내 메일을 보냈어요.", tone: "info" }
        : { text: "안내 메일을 또 보내지 못했어요. 메일 설정을 확인한 뒤 다시 보내 주세요.", tone: "error" };
    });
  }

  const result = load.result;
  const history = result?.state === "ready" ? result.history : null;
  const active = history?.active ?? null;

  return <div className={styles.form} aria-labelledby="admin-member-suspension" role="group">
    <h3 id="admin-member-suspension">이용 정지</h3>
    {!result && <p role="status">이용 정지 상태를 불러오고 있어요…</p>}
    {result?.state === "error" && <div role="alert">
      <p>일시적으로 이용 정지 상태를 불러오지 못했어요.</p>
      <button className="button primary" type="button" onClick={reload}>다시 시도</button>
    </div>}
    {result?.state === "missing" && <p role="alert">회원을 찾을 수 없어요.</p>}
    {history && (active
      ? <ActiveSuspension active={active} saving={saving || load.loading} liftReason={liftReason}
        onLiftReason={(value) => { setLiftReason(value); setNotice(null); }}
        onLift={() => lift(active)} onResend={() => resend(active.suspensionId, false)} />
      : <form onSubmit={(event) => { event.preventDefault(); suspend(); }} aria-label="이용 정지하기">
        <label>정지 기간
          <select value={days} disabled={saving || load.loading}
            onChange={(event) => setDays(Number(event.target.value) as MemberSuspensionDays)}>
            {memberSuspensionDays.map((value) => <option key={value} value={value}>{value}일</option>)}
          </select>
        </label>
        <label>회원에게 보이는 사유
          <textarea value={reason} maxLength={SUSPENSION_REASON_MAX} rows={3} disabled={saving || load.loading}
            aria-describedby="admin-member-suspension-hint"
            onChange={(event) => { setReason(event.target.value); setNotice(null); }} />
        </label>
        {/* 관리자 메모가 아니라 회원에게 알리는 문구다 (#1017-R1) */}
        <p className={styles.muted} id="admin-member-suspension-hint">
          이 사유는 정지 안내 메일과 마이페이지, 쓰기 거절 안내로 회원에게 그대로 보여요.
        </p>
        <button className="button primary" type="submit" disabled={saving || load.loading}>
          {saving ? "저장하고 있어요…" : "정지"}</button>
      </form>)}
    {doubt && <div role="alertdialog" aria-labelledby="admin-member-suspension-doubt">
      <p id="admin-member-suspension-doubt">{doubt.message}</p>
      <button className="button primary" type="button" disabled={saving}
        onClick={() => resend(doubt.suspensionId, true)}>그래도 보내기</button>{" "}
      <button className="button" type="button" disabled={saving} onClick={() => setDoubt(null)}>보내지 않기</button>
    </div>}
    {notice && <p className={notice.tone === "error" ? "error" : undefined} role={notice.tone === "error" ? "alert" : "status"}>
      {notice.text}</p>}
    {history && <SuspensionHistory items={history.items} />}
  </div>;
}

const mailLabels = {
  failed: "안내 메일을 보내지 못했어요",
  pending: "안내 메일 보내는 중이거나 결과를 확인하지 못했어요",
} as const;

function ActiveSuspension({ active, saving, liftReason, onLiftReason, onLift, onResend }: {
  active: Suspension;
  saving: boolean;
  liftReason: string;
  onLiftReason: (value: string) => void;
  onLift: () => void;
  onResend: () => void;
}) {
  const mail = suspensionMailState(active);
  return <>
    <dl className={styles.detailList}>
      <div><dt>상태</dt><dd><span className={styles.badge} data-pending>정지 중</span></dd></div>
      <div><dt>끝나는 시각 (KST)</dt><dd>{formatReportTime(active.endsAt)}</dd></div>
      <div><dt>정지 사유</dt><dd>{active.reason}</dd></div>
      <div><dt>처리한 관리자 ID</dt><dd>{active.suspendedBy}</dd></div>
      {/* 회원의 이메일 주소는 보이지 않는다 (#1017-R7) */}
      <div><dt>안내 메일</dt><dd>
        {mail === "sent" ? `안내 메일 보냄 · ${formatReportTime(active.noticeSentAt!)}` : mailLabels[mail]}
        {mail !== "sent" && <> <button type="button" className={styles.control} disabled={saving} onClick={onResend}>
          메일 다시 보내기</button></>}
      </dd></div>
    </dl>
    <form onSubmit={(event) => { event.preventDefault(); onLift(); }} aria-label="정지 해제하기">
      <label>해제 사유
        <textarea value={liftReason} maxLength={SUSPENSION_REASON_MAX} rows={2} disabled={saving}
          aria-describedby="admin-member-lift-hint" onChange={(event) => onLiftReason(event.target.value)} />
      </label>
      <p className={styles.muted} id="admin-member-lift-hint">해제 사유는 관리자만 봐요.</p>
      <button className="button primary" type="submit" disabled={saving}>{saving ? "저장하고 있어요…" : "정지 해제"}</button>
    </form>
  </>;
}

const dash = (value: string | null, time = false) => value === null ? "—" : time ? formatReportTime(value) : value;

function SuspensionHistory({ items }: { items: Suspension[] }) {
  return <>
    <h4 id="admin-member-suspension-history">정지 이력</h4>
    {items.length === 0 ? <p className={styles.muted}>정지 이력이 없어요.</p>
      : <div className={styles.tableWrap}>
        <table aria-labelledby="admin-member-suspension-history">
          <thead><tr>{["시작 시각 (KST)", "끝나는 시각 (KST)", "정지 사유", "처리한 관리자 ID", "해제 시각 (KST)", "해제 사유",
            "해제한 관리자 ID"].map((label) => <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{items.map((item) => <tr key={item.suspensionId}>
            <td className={styles.nowrap}>{formatReportTime(item.startsAt)}</td>
            <td className={styles.nowrap}>{formatReportTime(item.endsAt)}</td>
            <td>{item.reason}</td>
            <td>{item.suspendedBy}</td>
            <td className={styles.nowrap}>{dash(item.liftedAt, true)}</td>
            <td>{dash(item.liftReason)}</td>
            <td>{dash(item.liftedBy)}</td>
          </tr>)}</tbody>
        </table>
      </div>}
  </>;
}
