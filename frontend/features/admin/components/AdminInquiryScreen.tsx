"use client";

import { useMemo } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpInquirySource } from "../api/adminInquirySource";
import { inquirySearch } from "../utils/inquiryListState";
import { AdminInquiryManager, type InquiryHref } from "./AdminInquiryManager";

// 실제 /admin/inquiries의 주소. 데모와 같은 형식(`?status=…&page=…&inquiry=…`)을 쓴다 (#956-R3)
export const adminInquiryHref: InquiryHref = (target) => {
  const query = inquirySearch(target).toString();
  return `/admin/inquiries${query ? `?${query}` : ""}`;
};

// 실제 문의 관리. 서버 문의 API를 출처로 쓰고, 데모 전용 동작은 두지 않는다 (#956-R3·R4)
export function AdminInquiryScreen({ onOpenMember }: { onOpenMember?: (memberId: string) => void }) {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpInquirySource(dependencies.adminInquiries), [dependencies.adminInquiries]);
  return <AdminInquiryManager source={source} href={adminInquiryHref} onOpenMember={onOpenMember}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/inquiries")}`} />;
}
