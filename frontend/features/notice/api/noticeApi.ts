import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { ApiClient } from "../../../lib/http/apiClient.ts";

// 회원이 보는 공지 (#1065-R4). 관리자 ID와 version은 오지 않는다. ID는 화면에서 문자열로 다룬다
export type MemberNotice = {
  noticeId: string;
  title: string;
  body: string;
  createdAt: string;
  updatedAt: string | null;
};

// 한 묶음(20건)과 다음 묶음을 읽을 커서. 더 없으면 nextCursor가 null이다
export type MemberNoticeSlice = { items: MemberNotice[]; nextCursor: string | null };

const invalid = () => new ApplicationError("INVALID_RESPONSE", "공지 정보를 확인하지 못했어요.");

function record(value: unknown): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw invalid();
  return value as Record<string, unknown>;
}

const text = (value: unknown) => {
  if (typeof value !== "string") throw invalid();
  return value;
};
const time = (value: unknown) => {
  const result = text(value);
  if (Number.isNaN(Date.parse(result))) throw invalid();
  return result;
};

function memberNotice(value: unknown): MemberNotice {
  const dto = record(value);
  const id = dto.noticeId;
  if (typeof id !== "number" || !Number.isSafeInteger(id) || id < 1) throw invalid();
  return {
    noticeId: String(id),
    title: text(dto.title),
    body: text(dto.body),
    createdAt: time(dto.createdAt),
    updatedAt: dto.updatedAt === null ? null : time(dto.updatedAt),
  };
}

export function createNoticeApi(http: ApiClient) {
  return {
    // 최신 작성순 20건씩. cursor가 null이면 첫 묶음이고, 아니면 앞 묶음이 준 커서를 그대로 보낸다 (#1065-R4)
    async list(cursor: string | null, signal?: AbortSignal): Promise<MemberNoticeSlice> {
      const path = cursor === null ? "/notices" : `/notices?cursor=${encodeURIComponent(cursor)}`;
      const dto = record(await http.get<unknown>(path, signal));
      if (!Array.isArray(dto.items)) throw invalid();
      const next = dto.nextCursor;
      if (next !== null && (typeof next !== "string" || next === "")) throw invalid();
      return { items: dto.items.map(memberNotice), nextCursor: next };
    },
  };
}

export type NoticeApi = ReturnType<typeof createNoticeApi>;
