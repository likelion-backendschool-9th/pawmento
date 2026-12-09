"use client";

import { useEffect, useMemo, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpMemberListSource, createHttpMemberSource, createHttpSuspensionSource } from "../api/adminMemberSource";
import { AdminMemberExtras } from "./AdminMemberExtras";
import { AdminMemberList } from "./AdminMemberList";
import { AdminMemberLookup } from "./AdminMemberLookup";
import { AdminMemberSuspension } from "./AdminMemberSuspension";
import { adminReportHref } from "./AdminReportScreen";

// 실제 /admin/members. 검색어는 화면 주소에도 두지 않는다 (#665-R2). 찾은 회원 아래에 소유 수와 관련 신고를 연다 (#748-R3).
// 신고 ID를 누르면 그 신고의 상태 목록 옆에 상세가 열린다. 신고 화면은 신고 ID를 주소에 둔다 (#745-R1).
// 신고 상세의 ‘회원 보기’로 열리면 넘겨받은 회원 ID로 바로 조회하고, 받은 ID는 바로 비운다 (#745-R5).
// 검색 아래에 전체 회원 목록을 함께 읽는다. 넘겨받은 회원이 있어도 목록은 첫 페이지다 (#748-R5).
// 관련 신고 아래에 이용 정지 영역을 둔다 (#1017-R5)
export function AdminMemberScreen({ handoff = null, onTake }: { handoff?: string | null; onTake?: () => void }) {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpMemberSource(dependencies.adminMembers), [dependencies.adminMembers]);
  const listSource = useMemo(() => createHttpMemberListSource(dependencies.adminMembers), [dependencies.adminMembers]);
  const suspensionSource = useMemo(() => createHttpSuspensionSource(dependencies.adminMembers), [dependencies.adminMembers]);
  const [initial] = useState(handoff);
  useEffect(() => {
    if (handoff !== null) onTake?.();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  return <AdminMemberLookup source={source} placeholder="101 또는 닉네임#0101"
    initialQuery={initial === null ? null : { memberId: initial }} initialInput={initial ?? undefined}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/members")}`}
    list={(context) => <AdminMemberList source={listSource} {...context} />}>
    {(member, { request, deny, markSuspended }) => <>
      <AdminMemberExtras key={request} member={member} source={dependencies.adminMembers}
        reportHref={(item) => adminReportHref({ status: item.status, cursor: null, reportId: item.reportId })} onDenied={deny} />
      {/* 소유 수·관련 신고 아래에 이용 정지 영역을 연다 (#1017-R5) */}
      <AdminMemberSuspension key={`suspension-${request}`} member={member} source={suspensionSource} onDenied={deny}
        onActiveChange={markSuspended} />
    </>}
  </AdminMemberLookup>;
}
