import { ApplicationError } from "../application/ApplicationError.ts";

export type ApiErrorBody = {
  code?: string;
  message?: string;
};

export class ApiError extends ApplicationError {
  readonly status: number;
  // 오류 본문 전체. code·message 밖의 칸(예: 탈퇴 대기 로그인의 restoreKey, #701-S7)은 API 계층이 꺼내 쓴다
  readonly body: Readonly<Record<string, unknown>>;

  constructor(status: number, code: string, message: string, body: Readonly<Record<string, unknown>> = {}) {
    super(code, message);
    this.name = "ApiError";
    this.status = status;
    this.body = body;
  }
}

export type ApiClient = {
  get: <T>(path: string, signal?: AbortSignal) => Promise<T>;
  post: <T>(path: string, body?: unknown, signal?: AbortSignal) => Promise<T>;
  patch: <T>(path: string, body?: unknown) => Promise<T>;
  put: <T>(path: string, body?: unknown) => Promise<T>;
  // 본문은 회원 탈퇴의 본인 확인처럼 서버가 JSON 본문을 받는 DELETE에만 보낸다 (#701-S2)
  delete: (path: string, body?: unknown) => Promise<void>;
  postEmpty: (path: string, options?: PostEmptyOptions) => Promise<void>;
};

type PostEmptyOptions = { signal?: AbortSignal; omitBody?: boolean; expectedStatus?: number; notifyOnError?: boolean };

export type MultipartApiClient = ApiClient & { postForm: <T>(path: string, body: FormData, signal?: AbortSignal) => Promise<T> };
export type JsonDeleteApiClient = ApiClient & { deleteJson: <T>(path: string) => Promise<T> };

type FetchLike = typeof fetch;

export function createApiClient(options?: {
  baseUrl?: string;
  fetch?: FetchLike;
  // 서버가 오류로 답하면 던지기 전에 알린다. 앱 전체에서 같은 오류를 한곳에서 처리할 때 쓴다(#506-S12의 동의 화면 이동)
  onError?: (error: ApiError) => void;
}): MultipartApiClient & JsonDeleteApiClient {
  const baseUrl = options?.baseUrl ?? "/api/v1";
  const fetchImpl = options?.fetch ?? fetch;

  async function request<T>(
    path: string,
    init: RequestInit,
    { empty = false, expectedStatus, notifyOnError = true }: { empty?: boolean; expectedStatus?: number; notifyOnError?: boolean } = {},
  ): Promise<T> {
    const response = await fetchImpl(`${baseUrl}${path}`, {
      ...init,
      credentials: "include",
      headers: {
        Accept: "application/json",
        ...(init.body && !(init.body instanceof FormData) ? { "Content-Type": "application/json" } : {}),
        ...init.headers,
      },
    });

    if (response.ok && expectedStatus !== undefined && response.status !== expectedStatus)
      throw new ApplicationError("INVALID_RESPONSE", "서버 처리 결과를 확인하지 못했어요. 다시 확인해 주세요.");

    if (!response.ok) {
      const error = await readApiError(response);
      if (notifyOnError) options?.onError?.(error);
      throw error;
    }

    if (response.status === 204 || empty) return undefined as T;
    const text = await response.text();
    if (!text) return undefined as T;
    return JSON.parse(text) as T;
  }

  return {
    get: <T>(path: string, signal?: AbortSignal) => request<T>(path, { method: "GET", signal }),
    postForm: <T>(path: string, body: FormData, signal?: AbortSignal) => request<T>(path, { method: "POST", body, signal, headers: { "X-Pawmento-Upload": "1" } }),
    post: <T>(path: string, body?: unknown, signal?: AbortSignal) =>
      request<T>(path, {
        method: "POST",
        body: body === undefined ? "{}" : JSON.stringify(body),
        signal,
      }),
    patch: <T>(path: string, body?: unknown) =>
      request<T>(path, {
        method: "PATCH",
        body: JSON.stringify(body ?? {}),
      }),
    put: <T>(path: string, body?: unknown) =>
      request<T>(path, {
        method: "PUT",
        body: JSON.stringify(body ?? {}),
      }),
    delete: (path: string, body?: unknown) =>
      request<void>(path, { method: "DELETE", ...(body === undefined ? {} : { body: JSON.stringify(body) }) }, { empty: true }),
    deleteJson: <T>(path: string) => request<T>(path, { method: "DELETE" }),
    postEmpty: (path: string, options?: PostEmptyOptions) =>
      request<void>(
        path,
        {
          method: "POST",
          signal: options?.signal,
          ...(options?.omitBody ? {} : { body: "{}", headers: { "Content-Type": "application/json" } }),
        },
        { empty: true, expectedStatus: options?.expectedStatus, notifyOnError: options?.notifyOnError },
      ),
  };
}

async function readApiError(response: Response): Promise<ApiError> {
  let body: ApiErrorBody = {};
  try {
    body = (await response.json()) as ApiErrorBody;
  } catch {
    /* ignore non-JSON */
  }
  return new ApiError(
    response.status,
    body.code ?? "UNKNOWN",
    body.message ?? defaultMessage(response.status),
    body as Record<string, unknown>,
  );
}

function defaultMessage(status: number) {
  if (status === 401) return "로그인이 필요합니다.";
  if (status === 409) return "요청이 충돌했어요.";
  if (status === 400) return "입력값을 확인해 주세요.";
  return "요청을 처리하지 못했어요.";
}
