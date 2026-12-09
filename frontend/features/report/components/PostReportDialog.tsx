import { useId, useState, type FormEvent, type RefObject } from "react";
import {
  REPORT_REASON_DETAIL_MAX_LENGTH,
  REPORT_REASON_LABELS,
  type ReportApi,
  type ReportReasonType,
} from "@/features/report/api/reportApi";
import { canSubmitPostReport } from "@/features/report/utils/reportDialogState";
import { reportFailure } from "@/features/report/utils/reportFailure";
import styles from "./PostReportDialog.module.css";

const reasonTypes = Object.keys(REPORT_REASON_LABELS) as ReportReasonType[];

export function PostReportDialog({
  dialogRef,
  returnFocusRef,
  postId,
  postTitle,
  reports,
  onLoginRequired,
  notify,
}: {
  dialogRef: RefObject<HTMLDialogElement | null>;
  returnFocusRef: RefObject<HTMLButtonElement | null>;
  postId: string;
  postTitle: string;
  reports: ReportApi;
  onLoginRequired: () => void;
  notify: (message: string) => void;
}) {
  const titleId = useId();
  const postTitleId = useId();
  const detailId = useId();
  const detailCountId = useId();
  const [reasonType, setReasonType] = useState<ReportReasonType | null>(null);
  const [reasonDetail, setReasonDetail] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const requiresDetail = reasonType === "OTHER";
  const canSubmit = canSubmitPostReport({ reasonType, reasonDetail, submitting });

  function reset() {
    setReasonType(null);
    setReasonDetail("");
    setError("");

    // Safari는 마우스로 누른 버튼에 초점을 주지 않을 수 있다.
    returnFocusRef.current?.focus({ preventScroll: true });
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canSubmit || reasonType === null) return;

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
      className={styles.dialog}
      aria-labelledby={titleId}
      aria-describedby={postTitleId}
      onClose={reset}
      onCancel={(event) => {
        if (submitting) event.preventDefault();
      }}
    >
      <header className={styles.header}>
        <h2 id={titleId}>게시글 신고</h2>
        <p id={postTitleId}>{postTitle}</p>
      </header>
      <form className={styles.form} onSubmit={submit}>
        <div className={styles.fields}>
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
          <div className={styles.detail}>
            <div className={styles.detailHeading}>
              <label htmlFor={detailId}>상세 사유 <small>{requiresDetail ? "(필수)" : "(선택)"}</small></label>
              <small id={detailCountId}>{reasonDetail.length}/{REPORT_REASON_DETAIL_MAX_LENGTH}</small>
            </div>
            <textarea
              id={detailId}
              aria-describedby={detailCountId}
              required={requiresDetail}
              maxLength={REPORT_REASON_DETAIL_MAX_LENGTH}
              rows={3}
              value={reasonDetail}
              disabled={submitting}
              onChange={(event) => setReasonDetail(event.target.value)}
              placeholder="확인이 필요한 내용을 알려주세요."
            />
          </div>
        </div>
        {error && <p role="alert" className={`error ${styles.error}`}>{error}</p>}
        <footer className={styles.actions}>
          <button
            type="button"
            disabled={submitting}
            onClick={() => dialogRef.current?.close()}
          >
            <span>취소</span>
          </button>
          <button type="submit" disabled={!canSubmit}>
            <span>신고 접수</span>
          </button>
        </footer>
      </form>
    </dialog>
  );
}
