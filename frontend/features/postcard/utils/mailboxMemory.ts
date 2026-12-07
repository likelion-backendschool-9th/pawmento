import type { createDiaryReadApi } from "../../diary/api/diaryReadApi.ts";
import { jsonId } from "../../diary/api/diaryRequestValues.ts";
import type { DiaryReadEntry } from "../../diary/types/DiaryRead.ts";
import { geminiDataCenterLocationsUrl, geminiRecipients, geminiTransferContact, geminiTransferCountries } from "../../legal/geminiTransfer.ts";
import type { createMemberApi } from "../../member/api/memberApi.ts";
import type { createQuestionReadApi } from "../../question/api/questionReadApi.ts";
import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { isPostcardRequestConflict, isPostcardSourceNotFound, mailboxLoginRequiredError, type PostcardApi, type PostcardSource } from "../api/postcardApi.ts";
import { canRetryPostcardRequest } from "./mailboxView.ts";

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

function diaryMemory(diary: DiaryReadEntry) {
  return {
    kind: "memory",
    source: { kind: "DIARY", id: jsonId(diary.diaryId) },
    content: diary.content,
    photoUrl: firstPhoto(diary.attachments),
  } as const;
}

function answerMemory(answer: { answerId: string | number; question: string; content: string; attachments: MemoryAttachment[] }) {
  return {
    kind: "memory",
    source: { kind: "QUESTION_ANSWER", id: jsonId(String(answer.answerId)) },
    question: answer.question,
    content: answer.content,
    photoUrl: firstPhoto(answer.attachments),
  } as const;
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
  if (!account) throw mailboxLoginRequiredError();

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
    return diaryMemory(diary);
  }

  const answersPage = await api.listAnswers({ ...filters, page: index - diaryCount }, signal);
  const answer = answersPage?.items?.[0];
  if (
    !answer || String(answer.author?.memberId) !== account.id ||
    typeof answer.question !== "string" || typeof answer.content !== "string" ||
    !Array.isArray(answer.attachments)
  ) return memoryUnavailable();
  return answerMemory(answer);
}

type RetryMemoryApis = {
  api: Pick<PostcardApi, "get">;
  diaryRead: Pick<ReturnType<typeof createDiaryReadApi>, "get">;
  questionRead: Pick<ReturnType<typeof createQuestionReadApi>, "answer">;
};

export async function restoreMailboxMemory(
  { api, diaryRead, questionRead }: RetryMemoryApis,
  petId: string,
  postcardId: string,
  signal: AbortSignal,
) {
  if (!/^[1-9]\d*$/.test(postcardId)) {
    throw new ApplicationError("VALIDATION", "다시 만들 엽서의 주소를 확인해 주세요.");
  }
  const card = await api.get(petId, postcardId, signal);
  signal.throwIfAborted();
  if (card?.status !== "FAILED") {
    throw new ApplicationError("INVALID_RESPONSE", "실패한 엽서만 다시 만들 수 있어요.");
  }
  const { source } = card;
  if (
    (source?.kind !== "DIARY" && source?.kind !== "QUESTION_ANSWER") ||
    !Number.isSafeInteger(source.id) || source.id < 1
  ) return memoryUnavailable();

  const sourceId = String(source.id);
  try {
    const memory = source.kind === "DIARY"
      ? diaryMemory(await diaryRead.get(petId, sourceId))
      : answerMemory(await questionRead.answer(petId, sourceId, signal));
    return {
      kind: "restored", memory, note: card.note ?? undefined,
      thirdPartyConsent: false, overseasTransferConsent: false, adultConfirmed: false,
    } as const;
  } catch (cause) {
    if (isPostcardSourceNotFound(cause)) {
      return { kind: "missing", message: "원본 기록이 없어요.", action: "기억 뽑기" } as const;
    }
    throw cause;
  }
}

const sharedPostcardConsentNotice = {
  recipients: geminiRecipients,
  purpose: "엽서 그림 생성, Google의 오용 감시",
  items: "다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류",
  retention: "오용 감시 기록 55일",
};

export const postcardThirdPartyConsentNotice = {
  ...sharedPostcardConsentNotice,
  abuseMonitoring: "Google은 오용 감시를 위해 요청 내용과 결과를 55일 동안 보관해요. 이 자료는 정책 집행용 모델 학습에만 쓰이고, 안전 필터에 걸린 내용은 권한을 받은 Google 직원이 볼 수 있어요.",
  refusal: "동의하지 않을 수 있어요. 동의하지 않으면 AI 엽서를 만들 수 없어요",
};

export const postcardOverseasTransferConsentNotice = {
  ...sharedPostcardConsentNotice,
  contact: geminiTransferContact,
  countries: geminiTransferCountries,
  locationExplanation: "처리 지역은 Google이 정하므로 미리 특정할 수 없어요.",
  locationsUrl: geminiDataCenterLocationsUrl,
  timingAndMethod: "엽서를 요청할 때 네트워크로 보내요",
  refusal: "체크하지 않으면 보내지 않아요. 그러면 AI 엽서를 만들 수 없어요",
};

const postcardConsentVersion = 1;
export const postcardNoteLimit = 200;

type PostcardDraft = {
  source: PostcardSource | undefined;
  thirdPartyConsent: boolean;
  overseasTransferConsent: boolean;
  adultConfirmed: boolean;
  note?: string;
  noteRequired?: boolean;
  remainingAfterConflict?: number;
};

export function canRequestPostcard(draft: PostcardDraft): draft is PostcardDraft & { source: PostcardSource } {
  const { source, thirdPartyConsent, overseasTransferConsent, adultConfirmed, note, noteRequired, remainingAfterConflict } = draft;
  return source !== undefined && thirdPartyConsent && overseasTransferConsent && adultConfirmed
    && canRetryPostcardRequest(remainingAfterConflict)
    && (note ? note.length <= postcardNoteLimit && note.trim().length > 0 : !noteRequired);
}

export function createPostcardSubmission(api: Pick<PostcardApi, "request">, petId: string) {
  let submitted = false;
  return (draft: PostcardDraft, refreshUsage?: () => void) => {
    if (submitted || !canRequestPostcard(draft)) return;
    const { source, note } = draft;
    submitted = true;
    return api.request(petId, {
      source, ...(note ? { note } : {}),
      thirdPartyConsent: true, overseasTransferConsent: true, adultConfirmed: true, consentVersion: postcardConsentVersion,
    }).then(({ postcardId }) => {
      if (!Number.isSafeInteger(postcardId) || postcardId < 1) {
        throw new ApplicationError("INVALID_RESPONSE", "요청한 엽서를 확인하지 못했어요.");
      }
      return { kind: "accepted", href: `/pets/${petId}/garden/mailbox/${postcardId}` } as const;
    }).catch((cause: unknown) => {
      submitted = false;
      if (!isPostcardRequestConflict(cause)) throw cause;
      refreshUsage?.();
      return { kind: "conflict", message: cause.message, redrawLabel: "다시 고르기", noteLabel: "설명 더하기" } as const;
    });
  };
}
