"use client";

import { useMemo } from "react";
import { useApp } from "@/app/AppProvider";
import { createHttpQuestionSource } from "../api/adminQuestionSource";
import { questionSearch } from "../utils/questionListState";
import { AdminQuestionManager, type QuestionHref } from "./AdminQuestionManager";

// 실제 /admin/questions의 주소. 데모와 같은 형식(`?q=…&mode=…&status=…&page=…&question=…`)을 쓴다 (#750-R1)
export const adminQuestionHref: QuestionHref = (target) => {
  const query = questionSearch(target).toString();
  return `/admin/questions${query ? `?${query}` : ""}`;
};

// 실제 질문 관리. 서버 질문 API를 출처로 쓰고, 데모 전용 동작은 두지 않는다 (#750-R3)
export function AdminQuestionScreen() {
  const { dependencies } = useApp();
  const source = useMemo(() => createHttpQuestionSource(dependencies.adminQuestion), [dependencies.adminQuestion]);
  return <AdminQuestionManager source={source} href={adminQuestionHref}
    loginHref={`/sign-in?returnTo=${encodeURIComponent("/admin/questions")}`} />;
}
