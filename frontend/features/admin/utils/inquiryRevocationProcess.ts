import type {
  AdminInquiryDetailRow, AdminInquiryRevocationProcessed, AdminInquiryRevocationRow, AdminInquirySource,
} from "../types/adminInquiry.ts";
import { revocationStatusLabel } from "./inquiryListState.ts";

// 삭제 작업 한 줄과 안내 (#1019-R2). 상세 조회로 읽은 값은 지금 상태라 "삭제 작업"이고,
// 처리 뒤 다시 읽기가 실패해 처리 응답의 값을 보이는 동안은 "삭제 작업 (처리 당시)"다.
// 그동안은 작업이 그 사이 끝났는지 알 수 없으므로 지우는 중이라고 단정하지 않고 조회 실패를 알린다 (PR #1085 리뷰)
export const REVOCATION_STATUS_UNKNOWN = "지금 상태를 확인하지 못했어요. 상세를 다시 열어 확인해 주세요.";

export function revocationJobView(revocation: AdminInquiryRevocationRow, fromProcessResponse: boolean):
  { label: string; value: string; note: string | null } | null {
  if (!revocation.revocationId) return null;
  return {
    label: fromProcessResponse ? "삭제 작업 (처리 당시)" : "삭제 작업",
    value: `ID ${revocation.revocationId} · ${revocationStatusLabel(revocation.revocationStatus ?? "")}`,
    note: revocation.revocationStatus === "COMPLETED" ? null
      : fromProcessResponse ? REVOCATION_STATUS_UNKNOWN
        : "저장 위치를 지우는 중이에요. 상세를 다시 열면 지금 상태를 볼 수 있어요.",
  };
}

export type RevocationProcessResult = {
  processed: AdminInquiryRevocationProcessed;
  /** 다시 읽기에 성공하면 그 상세, 실패하면 처리 응답을 덮은 상세 */
  inquiry: AdminInquiryDetailRow;
  /** 처리 응답의 값을 보이는 중인지. 다시 읽기가 실패했을 때만 true */
  fromProcessResponse: boolean;
  /**
   * 이 화면이 문의를 읽은 뒤 다른 관리자가 바꿨는지. 처리는 version을 정확히 1 올리므로, 처리 응답의 version이
   * 읽은 version + 1이 아니면(이미 처리하고 답한 문의를 다시 누름) 또는 다시 읽은 version이 처리 응답과 다르면 true다.
   * true면 화면은 답변 문구를 채우지 않는다. 다시 읽기에 성공했으면 최신 답변과 충돌 안내를 보이고,
   * 실패했으면 최신 답변을 모르므로 읽은 version을 남겨 최신 불러오기 전에는 저장이 409로 막히게 한다 (PR #1085 리뷰)
   */
  changedAfterProcess: boolean;
  /** 다시 읽기의 실패 원인. 화면은 401·403을 다른 요청과 같이 처리한다 */
  reloadError?: unknown;
};

// 철회를 처리한 뒤 상세를 한 번 다시 읽는다 (#1019-R2). 처리 응답의 작업 상태는 처음 처리할 때 저장한 값이라
// 다시 누른 응답이면 지금 상태가 아니다. 처리 실패는 그대로 던지고, 다시 읽기 실패는 처리 응답 값으로 돌려준다
export async function processRevocationAndReload(source: AdminInquirySource, current: AdminInquiryDetailRow):
  Promise<RevocationProcessResult> {
  const processed = await source.processRevocation(current.id);
  const { status, version, ...revocation } = processed;
  const changedBeforeProcess = version !== current.version + 1;
  // 다른 관리자가 바꾼 문의면 답변 칸은 읽은 값 그대로 두고 version도 읽은 값으로 남긴다. 새 version을 쓰려면 최신 불러오기를 거친다
  const fromResponse: AdminInquiryDetailRow = changedBeforeProcess
    ? { ...current, locationRevocation: { eraseStoredLocations: current.locationRevocation?.eraseStoredLocations ?? false, ...revocation } }
    : { ...current, status, version,
      locationRevocation: { eraseStoredLocations: current.locationRevocation?.eraseStoredLocations ?? false, ...revocation } };
  try {
    const inquiry = await source.get(current.id);
    return { processed, inquiry, fromProcessResponse: false,
      changedAfterProcess: changedBeforeProcess || inquiry.version !== version };
  } catch (reloadError) {
    return { processed, inquiry: fromResponse, fromProcessResponse: true, changedAfterProcess: changedBeforeProcess, reloadError };
  }
}
