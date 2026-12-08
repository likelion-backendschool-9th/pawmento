"use client";

import { useEffect, useMemo, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpMemberSource } from "../api/adminMemberSource";
import { AdminMemberLookup } from "./AdminMemberLookup";

// 실제 /admin/members. 검색어는 화면 주소에도 두지 않는다. 소유 수와 신고 이력은 #748이 연결될 때 연다 (#665-R2).
// 신고 상세의 ‘회원 보기’로 열리면 넘겨받은 회원 ID로 바로 조회하고, 받은 ID는 바로 비운다 (#745-R5)
export function AdminMemberScreen({ handoff = null, onTake }: { handoff?: string | null; onTake?: () => void }) {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpMemberSource(dependencies.adminMembers), [dependencies.adminMembers]);
  const [initial] = useState(handoff);
  useEffect(() => {
    if (handoff !== null) onTake?.();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  return <AdminMemberLookup source={source} placeholder="101 또는 닉네임#0101"
    initialQuery={initial === null ? null : { memberId: initial }} initialInput={initial ?? undefined}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/members")}`} />;
}
