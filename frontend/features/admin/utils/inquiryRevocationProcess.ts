import type {
  AdminInquiryDetailRow, AdminInquiryRevocationProcessed, AdminInquiryRevocationRow, AdminInquirySource,
} from "../types/adminInquiry.ts";
import { revocationStatusLabel } from "./inquiryListState.ts";

// 삭제 작업 한 줄과 안내 (#1019-R2). 상세 조회로 읽은 값은 지금 상태라 "삭제 작업"이고,
// 처리 뒤 다시 읽기가 실패해 처리 응답의 값을 보이는 동안은 "삭제 작업 (처리 당시)"다
export function revocationJobView(revocation: AdminInquiryRevocationRow, fromProcessResponse: boolean):
  { label: string; value: string; note: string | null } | null {
  if (!revocation.revocationId) return null;
  return {
    label: fromProcessResponse ? "삭제 작업 (처리 당시)" : "삭제 작업",
    value: `ID ${revocation.revocationId} · ${revocationStatusLabel(revocation.revocationStatus ?? "")}`,
    note: revocation.revocationStatus === "COMPLETED" ? null : "저장 위치를 지우는 중이에요. 상세를 다시 열면 지금 상태를 볼 수 있어요.",
  };
}

export type RevocationProcessResult = {
  processed: AdminInquiryRevocationProcessed;
  /** 다시 읽기에 성공하면 그 상세, 실패하면 처리 응답을 덮은 상세 */
  inquiry: AdminInquiryDetailRow;
  /** 처리 응답의 값을 보이는 중인지. 다시 읽기가 실패했을 때만 true */
  fromProcessResponse: boolean;
  /** 다시 읽기의 실패 원인. 화면은 401·403을 다른 요청과 같이 처리한다 */
  reloadError?: unknown;
};

// 철회를 처리한 뒤 상세를 한 번 다시 읽는다 (#1019-R2). 처리 응답의 작업 상태는 처음 처리할 때 저장한 값이라
// 다시 누른 응답이면 지금 상태가 아니다. 처리 실패는 그대로 던지고, 다시 읽기 실패는 처리 응답 값으로 돌려준다
export async function processRevocationAndReload(source: AdminInquirySource, current: AdminInquiryDetailRow):
  Promise<RevocationProcessResult> {
  const processed = await source.processRevocation(current.id);
  const { status, version, ...revocation } = processed;
  const fromResponse: AdminInquiryDetailRow = { ...current, status, version,
    locationRevocation: { eraseStoredLocations: current.locationRevocation?.eraseStoredLocations ?? false, ...revocation } };
  try {
    return { processed, inquiry: await source.get(current.id), fromProcessResponse: false };
  } catch (reloadError) {
    return { processed, inquiry: fromResponse, fromProcessResponse: true, reloadError };
  }
}
