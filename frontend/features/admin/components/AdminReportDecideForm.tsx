import type { AdminReportDetailItem, AdminReportResolution } from "../types/adminReport";
import {
  hidesOnlyReport, REPORT_NOTE_MAX, reportBundle, reportBundleLabel, reportMineNotice, reportResolutionLabels,
} from "../utils/reportDecideState";
import styles from "./AdminWorkspace.module.css";

export type ReportDecideInput = {
  resolution: AdminReportResolution;
  note: string;
  /** 처리 영역에 보일 안내. conflict면 ‘최신 불러오기’를 함께 둔다 */
  message: string | null;
  conflict: boolean;
  /** 같은 글 대기 신고도 같은 결과로 처리할지. 기본은 꺼져 있다 (#1088-R4) */
  bundle: boolean;
};

export const initialDecideInput: ReportDecideInput = { resolution: "RESOLVED", note: "", message: null, conflict: false, bundle: false };

// 대기 신고의 처리 영역 (#746-R1·R3). 데모와 실제가 함께 쓰고, 입력 값은 상세가 들고 있어
// ‘최신 불러오기’로 상세를 다시 읽어도 고른 결과와 메모가 남는다
export function AdminReportDecideForm({ detail, input, saving, onChange, onSubmit, onReload }: {
  detail: AdminReportDetailItem;
  input: ReportDecideInput;
  saving: boolean;
  onChange: (input: ReportDecideInput) => void;
  onSubmit: () => void;
  onReload: () => void;
}) {
  const hint = input.resolution === "RESOLVED" && hidesOnlyReport(detail);
  const bundle = reportBundle(detail);
  return <form className={styles.form} aria-labelledby="admin-report-decide" onSubmit={(event) => {
    event.preventDefault();
    onSubmit();
  }}>
    <h3 id="admin-report-decide">신고 처리</h3>
    <label>처리 결과
      <select value={input.resolution} disabled={saving} aria-describedby={hint ? "admin-report-decide-hint" : undefined}
        onChange={(event) => onChange({ ...input, resolution: event.target.value === "DISMISSED" ? "DISMISSED" : "RESOLVED" })}>
        {(["RESOLVED", "DISMISSED"] as const).map((value) =>
          <option key={value} value={value}>{reportResolutionLabels[value]}</option>)}
      </select>
    </label>
    {/* 공개 글만 숨기고 나머지는 신고만 처리한다 (#92-S3) */}
    {hint && <p className={styles.muted} id="admin-report-decide-hint">공개 글이 아니라 신고만 처리돼요</p>}
    <label>처리 메모
      <textarea value={input.note} maxLength={REPORT_NOTE_MAX} rows={3} disabled={saving}
        aria-invalid={input.message !== null && !input.conflict || undefined}
        aria-describedby={input.message ? "admin-report-decide-message" : undefined}
        onChange={(event) => onChange({ ...input, note: event.target.value, message: input.conflict ? input.message : null })} />
    </label>
    {/* 같은 글 대기 신고 묶어 처리 (#1088-R4). 내가 신고한 것은 묶지 않고 안내만 한다 */}
    {bundle.others.length > 0 && <label className={styles.checkboxLabel}>
      <input type="checkbox" checked={input.bundle} disabled={saving}
        onChange={(event) => onChange({ ...input, bundle: event.target.checked })} />
      {reportBundleLabel(bundle)}
    </label>}
    {bundle.mineCount > 0 && <p className={styles.muted}>{reportMineNotice(bundle.mineCount)}</p>}
    {input.message && <div role="alert">
      <p className="error" id="admin-report-decide-message">{input.message}</p>
      {input.conflict && <button className="button" type="button" onClick={onReload}>최신 불러오기</button>}
    </div>}
    <button className="button primary" type="submit" disabled={saving}>{saving ? "저장하고 있어요…" : "처리 결과 저장"}</button>
  </form>;
}
