"use client";

import { useMemo } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpMemberSource } from "../api/adminMemberSource";
import { AdminMemberLookup } from "./AdminMemberLookup";

// 실제 /admin/members. 검색어는 화면 주소에도 두지 않는다. 소유 수와 신고 이력은 #748이 연결될 때 연다 (#665-R2)
export function AdminMemberScreen() {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpMemberSource(dependencies.adminMembers), [dependencies.adminMembers]);
  return <AdminMemberLookup source={source} placeholder="101 또는 닉네임#0101"
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/members")}`} />;
}
