import type { WalkRecord } from "../types/WalkRecord.ts";
import { formatMonthDay, seoulDate, walkEndedAt } from "./walkRecord.ts";

const clock = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", hour: "numeric", minute: "2-digit", hour12: true,
});

// "오후 7:10 – 7:42". 오전·오후가 같으면 끝 시각에서 뺀다.
export function walkTimeRange(walk: WalkRecord): string {
  const from = clock.format(new Date(walk.startedAt));
  const to = clock.format(new Date(walkEndedAt(walk)));
  return `${from} – ${from.slice(0, 2) === to.slice(0, 2) ? to.slice(3) : to}`;
}

// 산책 기록 창에 보일 것(#1007-S19). 진행 중인 산책은 공유·삭제를 숨기고, 데모 계정의 예시 산책은 지우지 않는다.
export function walkRecordDialogView(walk: WalkRecord, demo: boolean) {
  const inProgress = walk.status === "IN_PROGRESS";
  const day = formatMonthDay(seoulDate(walk.startedAt));
  return {
    day,
    title: `${day}의 산책`,
    range: walkTimeRange(walk),
    interrupted: walk.status === "INTERRUPTED",
    canShare: !inProgress,
    canDelete: !inProgress && !demo,
  };
}
