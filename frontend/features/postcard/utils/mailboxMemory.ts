import type { createDiaryReadApi } from "../../diary/api/diaryReadApi.ts";
import { jsonId } from "../../diary/api/diaryRequestValues.ts";
import type { createMemberApi } from "../../member/api/memberApi.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError } from "../../../lib/http/apiClient.ts";
import type { PostcardApi, PostcardSource } from "../api/postcardApi.ts";

export type MailboxMemoryApis = {
  member: Pick<ReturnType<typeof createMemberApi>, "current">;
  diaryRead: Pick<ReturnType<typeof createDiaryReadApi>, "list">;
  api: Pick<PostcardApi, "listAnswers">;
};

type MemoryAttachment = {
  type: "IMAGE" | "AUDIO";
  available: boolean;
  thumbnailUrl: string | null;
};

function firstPhoto(attachments: MemoryAttachment[]) {
  return attachments.find((file) => file.type === "IMAGE" && file.available && file.thumbnailUrl)?.thumbnailUrl ?? null;
}

function memoryUnavailable(): never {
  throw new ApplicationError("INVALID_RESPONSE", "기억을 불러오지 못했어요. 다시 뽑아 주세요.");
}

export async function drawMailboxMemory(
  { member, diaryRead, api }: MailboxMemoryApis,
  petId: string,
  signal: AbortSignal,
  random = Math.random,
) {
  const account = await member.current();
  signal.throwIfAborted();
  if (!account) throw new ApiError(401, "UNKNOWN", "로그인이 필요합니다.");

  const filters = { petId, authorMemberId: account.id };
  const [diaries, answers] = await Promise.all([
    diaryRead.list({ ...filters, page: 0, size: 1 }, signal),
    api.listAnswers({ ...filters, page: 0 }, signal),
  ]);
  signal.throwIfAborted();

  const diaryCount = diaries.totalElements;
  const answerCount = answers?.totalElements;
  const total = diaryCount + answerCount;
  if (!Number.isSafeInteger(answerCount) || answerCount < 0 || !Number.isSafeInteger(total)) return memoryUnavailable();
  if (total === 0) return {
    kind: "empty",
    title: "내가 쓴 기록이 없어요",
    links: [
      { href: `/pets/${petId}/diary/new`, label: "다이어리 쓰기" },
      { href: `/pets/${petId}/questions/history`, label: "질문 보러 가기" },
    ],
  } as const;

  const index = Math.floor(random() * total);
  if (index < diaryCount) {
    const { items: [diary] } = await diaryRead.list({ ...filters, page: index, size: 1 }, signal);
    if (!diary || diary.author.memberId !== account.id) return memoryUnavailable();
    return {
      kind: "memory",
      source: { kind: "DIARY", id: jsonId(diary.diaryId) },
      content: diary.content,
      photoUrl: firstPhoto(diary.attachments),
    } as const;
  }

  const answersPage = await api.listAnswers({ ...filters, page: index - diaryCount }, signal);
  const answer = answersPage?.items?.[0];
  if (
    !answer || String(answer.author?.memberId) !== account.id ||
    typeof answer.question !== "string" || typeof answer.content !== "string" ||
    !Array.isArray(answer.attachments)
  ) return memoryUnavailable();
  return {
    kind: "memory",
    source: { kind: "QUESTION_ANSWER", id: jsonId(String(answer.answerId)) },
    question: answer.question,
    content: answer.content,
    photoUrl: firstPhoto(answer.attachments),
  } as const;
}

export const postcardConsentNotice = "다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종이 외부 AI 서비스(Cloudflare Workers AI)로 보내져요.";

export function canRequestPostcard(source: PostcardSource | undefined, consent: boolean): source is PostcardSource {
  return source !== undefined && consent;
}

export function createPostcardSubmission(api: Pick<PostcardApi, "request">, petId: string) {
  let submitted = false;
  return (source: PostcardSource | undefined, consent: boolean) => {
    if (submitted || !canRequestPostcard(source, consent)) return;
    submitted = true;
    return api.request(petId, { source, consent: true }).then(({ postcardId }) => {
      if (!Number.isSafeInteger(postcardId) || postcardId < 1) {
        throw new ApplicationError("INVALID_RESPONSE", "요청한 엽서를 확인하지 못했어요.");
      }
      return `/pets/${petId}/garden/mailbox/${postcardId}`;
    }).catch((cause: unknown) => {
      submitted = false;
      throw cause;
    });
  };
}
