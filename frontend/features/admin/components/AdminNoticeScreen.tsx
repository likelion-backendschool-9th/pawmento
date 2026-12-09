"use client";

import { useMemo } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpNoticeSource } from "../api/adminNoticeSource";
import { noticeSearch } from "../utils/noticeListState";
import { AdminNoticeManager, type NoticeHref } from "./AdminNoticeManager";

// 실제 /admin/notices의 주소. 데모와 같은 형식(`?page=…&notice=…`)을 쓴다 (#1065-R6)
export const adminNoticeHref: NoticeHref = (target) => {
  const query = noticeSearch(target).toString();
  return `/admin/notices${query ? `?${query}` : ""}`;
};

// 서버 관리자 계정의 `/admin/notices` (#1065-R6). 데모 계정은 AdminScreen의 공지 탭을 그대로 쓴다
export function AdminNoticeScreen() {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpNoticeSource(dependencies.adminNotices), [dependencies.adminNotices]);
  return <AdminNoticeManager source={source} href={adminNoticeHref}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/notices")}`} />;
}
