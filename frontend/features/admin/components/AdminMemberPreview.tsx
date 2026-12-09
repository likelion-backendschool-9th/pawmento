import { useMemo } from "react";
import { createPreviewMemberListSource, createPreviewMemberSource } from "../api/adminMemberSource";
import type { AdminMemberSuspensionSource } from "../types/adminMember";
import { createPreviewMemberReportSource, type PreviewReport } from "../utils/adminPreviewData";
import { AdminMemberExtras } from "./AdminMemberExtras";
import { AdminMemberList } from "./AdminMemberList";
import { AdminMemberLookup } from "./AdminMemberLookup";
import { AdminMemberSuspension } from "./AdminMemberSuspension";
import { previewReportHref } from "./AdminWorkspace";

// 데모 회원 조회. 실제 화면과 같은 검색 화면과 소유 수·관련 신고 표, 전체 회원 목록에 예시 출처를 넘긴다 (#794, #665-R2, #748-R3·R5).
// 마지막 조건은 데모 화면이 들고 있다. 일시 오류에서 다시 시도하거나 메뉴를 옮겼다 와도 같은 조건으로 다시 찾는다 (#794-S3)
export function AdminMemberPreview({ reports, suspensions, query, onSearch }: {
  reports: PreviewReport[];
  /** 데모 이용 정지 출처. 데모 화면이 들고 있어 메뉴를 옮겨도 정지 상태가 이어진다 (#1017-S8) */
  suspensions: AdminMemberSuspensionSource;
  query: string | null;
  onSearch: (query: string | null) => void;
}) {
  const source = useMemo(() => createPreviewMemberSource(), []);
  const listSource = useMemo(() => createPreviewMemberListSource(), []);
  const reportSource = useMemo(() => createPreviewMemberReportSource(reports), [reports]);
  return <AdminMemberLookup source={source} placeholder="예시-101 또는 예시회원#0101"
    initialQuery={query} initialInput={query ?? ""} onSubmit={onSearch}
    list={(context) => <AdminMemberList source={listSource} {...context} />}>
    {(member, { request, deny, markSuspended }) => <>
      <AdminMemberExtras key={request} member={member} source={reportSource}
        reportHref={(item) => previewReportHref({ status: item.status, reportId: item.reportId })} onDenied={deny} />
      <AdminMemberSuspension key={`suspension-${request}`} member={member} source={suspensions} onDenied={deny}
        onActiveChange={markSuspended} />
    </>}
  </AdminMemberLookup>;
}
