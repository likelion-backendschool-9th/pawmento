import { useId, useState, type FormEvent, type RefObject } from "react";
import {
  REPORT_REASON_DETAIL_MAX_LENGTH,
  REPORT_REASON_LABELS,
  type ReportApi,
  type ReportReasonType,
} from "@/features/report/api/reportApi";
import { reportFailure } from "@/features/report/utils/reportFailure";
import styles from "./PostReportDialog.module.css";

const reasonTypes = Object.keys(REPORT_REASON_LABELS) as ReportReasonType[];

export function PostReportDialog({
  dialogRef,
  postId,
  reports,
  onLoginRequired,
  notify,
}: {
  dialogRef: RefObject<HTMLDialogElement | null>;
  postId: string;
  reports: ReportApi;
  onLoginRequired: () => void;
  notify: (message: string) => void;
}) {
  const titleId = useId();
  const [reasonType, setReasonType] = useState<ReportReasonType | null>(null);
  const [reasonDetail, setReasonDetail] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const requiresDetail = reasonType === "OTHER";
  const cannotSubmit = submitting || !reasonType || (requiresDetail && !reasonDetail.trim());

  function reset() {
    setReasonType(null);
    setReasonDetail("");
    setError("");
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (cannotSubmit) return;

    setSubmitting(true);
    setError("");
    try {
      await reports.reportPost(postId, { reasonType, reasonDetail });
    } catch (cause) {
      if (!dialogRef.current?.open) return;
      const failure = reportFailure(cause);
      if (failure.kind === "login-required") {
        dialogRef.current.close();
        onLoginRequired();
      } else {
        setError(failure.message);
      }
      return;
    } finally {
      setSubmitting(false);
    }

    if (!dialogRef.current?.open) return;
    dialogRef.current.close();
    notify("신고를 접수했어요.");
  }

  return (
    <dialog
      ref={dialogRef}
      className="dialog"
      aria-labelledby={titleId}
      onClose={reset}
      onCancel={(event) => {
        if (submitting) event.preventDefault();
      }}
    >
      <h2 id={titleId}>게시글 신고</h2>
      <form className="form-stack" onSubmit={submit}>
        <fieldset disabled={submitting} className={styles.reasons}>
          <legend>신고 사유</legend>
          {reasonTypes.map((reason) => (
            <label key={reason} className={styles.reasonLabel}>
              <input
                type="radio"
                name="reasonType"
                value={reason}
                checked={reasonType === reason}
                onChange={() => setReasonType(reason)}
                className={styles.reasonRadio}
              />
              {REPORT_REASON_LABELS[reason]}
            </label>
          ))}
        </fieldset>
        <label>
          <span>상세 사유 {requiresDetail ? "(필수)" : "(선택)"}</span>
          <textarea
            required={requiresDetail}
            maxLength={REPORT_REASON_DETAIL_MAX_LENGTH}
            rows={4}
            value={reasonDetail}
            disabled={submitting}
            onChange={(event) => setReasonDetail(event.target.value)}
          />
        </label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="dialog-actions">
          <button
            type="button"
            className="button secondary"
            disabled={submitting}
            onClick={() => dialogRef.current?.close()}
          >
            취소
          </button>
          <button type="submit" className="button primary" disabled={cannotSubmit}>
            신고 접수
          </button>
        </div>
      </form>
    </dialog>
  );
}
