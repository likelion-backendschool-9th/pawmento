import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { ApiError, type ApiClient } from "../../../lib/http/apiClient.ts";

type PostcardId = number | string;
type PostcardStatus = "PROCESSING" | "COMPLETED" | "FAILED";
export type PostcardSource = { kind: "DIARY" | "QUESTION_ANSWER"; id: number };

type PostcardAnswer = {
  answerId: number;
  question: string;
  content: string;
  author: { memberId: number | string };
  attachments: {
    type: "IMAGE" | "AUDIO";
    available: boolean;
    contentUrl: string | null;
    thumbnailUrl: string | null;
  }[];
};

export type ServerPostcard = {
  postcardId: number;
  petId: number;
  source: PostcardSource;
  status: PostcardStatus;
  title: string;
  text: string;
  note: string | null;
  imageUrl: string | null;
  createdAt: string;
  completedAt: string | null;
  errorMessage: string | null;
};

export type PostcardUsage = {
  beta: boolean;
  dailyLimit: number;
  usedToday: number;
  remainingToday: number;
};

export type PostcardPage = { items: ServerPostcard[]; nextCursor: number | null };
type PostcardRequest = {
  source: PostcardSource;
  note?: string;
  thirdPartyConsent: true;
  overseasTransferConsent: true;
  adultConfirmed: true;
  consentVersion: number;
};

export function createPostcardApi(http: ApiClient) {
  const petQuery = (petId: PostcardId) => `petId=${encodeURIComponent(petId)}`;
  const detailPath = (petId: PostcardId, postcardId: PostcardId) =>
    `/postcards/${encodeURIComponent(postcardId)}?${petQuery(petId)}`;

  return {
    usage(petId: PostcardId, signal?: AbortSignal) {
      return http.get<PostcardUsage>(`/postcards/usage?${petQuery(petId)}`, signal);
    },
    list({ petId, size = 20, cursor }: { petId: PostcardId; size?: number; cursor?: PostcardId }, signal?: AbortSignal) {
      const query = new URLSearchParams({ petId: String(petId), size: String(size) });
      if (cursor !== undefined) query.set("cursor", String(cursor));
      return http.get<PostcardPage>(`/postcards?${query}`, signal);
    },
    get(petId: PostcardId, postcardId: PostcardId, signal?: AbortSignal) {
      return http.get<ServerPostcard>(detailPath(petId, postcardId), signal);
    },
    listAnswers({ petId, authorMemberId, page }: { petId: string; authorMemberId: string; page: number }, signal?: AbortSignal) {
      const query = new URLSearchParams({ petId, authorMemberId, page: String(page), size: "1" });
      return http.get<{ items: PostcardAnswer[]; totalElements: number }>(`/questions/answers?${query}`, signal);
    },
    request(petId: PostcardId, input: PostcardRequest) {
      return http.post<Pick<ServerPostcard, "postcardId" | "status">>(`/postcards?${petQuery(petId)}`, input);
    },
    remove(petId: PostcardId, postcardId: PostcardId) {
      return http.delete(detailPath(petId, postcardId));
    },
  };
}

export type PostcardApi = ReturnType<typeof createPostcardApi>;

export async function getPostcardImage(imageUrl: string, signal?: AbortSignal) {
  const response = await fetch(imageUrl, { credentials: "include", signal });
  if (!response.ok) {
    throw new ApiError(response.status, "UNKNOWN", "엽서 그림을 불러오지 못했어요.");
  }
  return response.blob();
}

export async function removeConfirmedPostcard(
  api: Pick<PostcardApi, "remove" | "get">,
  petId: PostcardId,
  postcardId: PostcardId,
  confirmed: boolean,
) {
  if (!confirmed) return false;
  try {
    await api.remove(petId, postcardId);
    return true;
  } catch (cause) {
    if (cause instanceof ApiError && cause.status === 401) throw cause;

    try {
      await api.get(petId, postcardId);
    } catch (lookupError) {
      if (lookupError instanceof ApiError) {
        if (lookupError.status === 401) throw lookupError;
        if (lookupError.status === 404) return true;
      }
    }
    throw cause;
  }
}

export function mailboxLoginRequiredError() {
  return new ApiError(401, "UNKNOWN", "로그인이 필요합니다.");
}

export function isPostcardRequestConflict(cause: unknown): cause is ApiError & { status: 409 } {
  return cause instanceof ApiError && cause.status === 409;
}

export function isPostcardSourceNotFound(cause: unknown) {
  return cause instanceof ApiError && cause.status === 404;
}

export function mailboxRequestFailure(cause: unknown, fallback: string) {
  if (cause instanceof ApiError && cause.status === 401) {
    return { kind: "session-lost" } as const;
  }
  return {
    kind: "message",
    message: cause instanceof ApplicationError ? cause.message : fallback,
  } as const;
}

export function mailboxUsageFailure(cause: unknown) {
  return mailboxRequestFailure(cause, "엽서 남은 횟수를 불러오지 못했어요.");
}
