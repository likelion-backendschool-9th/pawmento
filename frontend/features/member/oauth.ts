// 소셜 로그인 시작과 콜백 확인
// 백엔드는 세션 없이 쿠키만 쓰므로, state를 만들고 비교하는 일은 화면이 한다

import type { Account } from "./types/account.ts";
import type { RestoreDates } from "./utils/withdrawalRestore.ts";
import { adminLoginDestination } from "./utils/adminLoginDestination.ts";

export type SocialProvider = "kakao" | "google";

type StoredRequest = { provider: SocialProvider; state: string; returnTo: string };

type KeyValueStorage = Pick<Storage, "getItem" | "setItem" | "removeItem">;

const STORAGE_KEY = "pawmento.socialLogin";

const AUTHORIZE_URL: Record<SocialProvider, string> = {
  kakao: "https://kauth.kakao.com/oauth/authorize",
  google: "https://accounts.google.com/o/oauth2/v2/auth",
};

export function isSocialProvider(value: string): value is SocialProvider {
  return value === "kakao" || value === "google";
}

// 인가 요청과 토큰 교환에 같은 값을 써야 한다. 다르면 제공자가 code를 거절한다
export function callbackUri(origin: string, provider: SocialProvider) {
  return `${origin}/auth/callback/${provider}`;
}

// state를 이 탭에 저장하고, 이동할 인가 주소를 돌려준다
export function startSocialLogin(input: {
  provider: SocialProvider;
  clientId: string;
  origin: string;
  returnTo: string;
  storage: KeyValueStorage;
  createState?: () => string;
}): string {
  const state = (input.createState ?? (() => crypto.randomUUID()))();
  const stored: StoredRequest = { provider: input.provider, state, returnTo: input.returnTo };
  input.storage.setItem(STORAGE_KEY, JSON.stringify(stored));
  // 그만둔 연결 요청이 남아 있으면 이 로그인의 콜백을 연결로 읽는다. 로그인을 시작할 때 지운다 (#949 리뷰)
  input.storage.removeItem(LINK_STORAGE_KEY);

  return authorizeUrl(input.provider, input.clientId, input.origin, state);
}

// 로그인과 연결이 같은 인가 주소를 쓴다. 콜백 주소도 같아서 제공자 콘솔에 주소를 더 등록하지 않는다 (#927)
function authorizeUrl(provider: SocialProvider, clientId: string, origin: string, state: string): string {
  const params = new URLSearchParams({
    response_type: "code",
    client_id: clientId,
    redirect_uri: callbackUri(origin, provider),
    state,
    // 브라우저에 로그인된 제공자 계정으로 바로 넘어가지 않고 계정을 고르게 한다. 카카오·구글 모두 같은 값이다 (#455)
    prompt: "select_account",
  });
  // 카카오는 동의 항목을 콘솔에서 정하고, 구글은 요청에 범위를 적는다
  if (provider === "google") {
    params.set("scope", "openid email profile");
    // 탈퇴 회원을 하드 삭제할 때 연결을 끊으려면 refresh 토큰이 필요하다. 구글은 처음 동의할 때만 준다 (#155-S28)
    params.set("access_type", "offline");
  }
  return `${AUTHORIZE_URL[provider]}?${params}`;
}

// 콜백에서 한 번만 부른다. 맞든 틀리든 저장한 값은 지워서 같은 state를 다시 쓸 수 없게 한다
export function consumeSocialLogin(input: {
  provider: SocialProvider;
  state: string | null;
  storage: KeyValueStorage;
}): { returnTo: string } | null {
  const raw = input.storage.getItem(STORAGE_KEY);
  input.storage.removeItem(STORAGE_KEY);
  if (!raw || !input.state) return null;

  let stored: StoredRequest;
  try {
    stored = JSON.parse(raw);
  } catch {
    return null;
  }
  if (stored.provider !== input.provider || stored.state !== input.state) return null;
  return { returnTo: stored.returnTo };
}

// 콜백에서 로그인에 실패하면 문구를 이 탭에 잠깐 적어 두고 로그인 화면으로 돌아간다.
// 로그인 화면은 한 번 꺼내 팝업으로 보여 주고 지워서, 새로고침해도 다시 뜨지 않는다 (#440)
const ERROR_STORAGE_KEY = "pawmento.socialLoginError";

export function rememberSocialLoginError(storage: KeyValueStorage, message: string) {
  storage.setItem(ERROR_STORAGE_KEY, message);
}

export function takeSocialLoginError(storage: KeyValueStorage): string | null {
  const message = storage.getItem(ERROR_STORAGE_KEY);
  storage.removeItem(ERROR_STORAGE_KEY);
  return message;
}

// 소셜 로그인이 409 WITHDRAWAL_PENDING이면 콜백 화면이 그 안내의 복구 키를 남기고, 로그인 화면이 꺼내 복구를 묻는다.
// 복구 쿠키는 서버가 409 응답에 함께 줘서 브라우저에 있다. 키는 탭 저장소(sessionStorage)라 다른 탭과 섞이지 않는다.
// 꺼내면 지워져 새로고침해도 다시 묻지 않는다 (#701-S7)
const RESTORE_STORAGE_KEY = "pawmento.socialLoginRestore";

const RESTORE_DATES_STORAGE_KEY = "pawmento.socialLoginRestoreDates";

export function rememberSocialRestore(storage: KeyValueStorage, restoreKey: string, dates: RestoreDates | null = null) {
  storage.setItem(RESTORE_STORAGE_KEY, restoreKey);
  // 날짜는 없어도 되는 정보다. 저장하지 못해도(용량 제한 등) 복구 키로 로그인 화면의 복구가 이어진다 (#906 리뷰)
  try {
    if (dates) storage.setItem(RESTORE_DATES_STORAGE_KEY, JSON.stringify(dates));
    else storage.removeItem(RESTORE_DATES_STORAGE_KEY);
  } catch {
    // 날짜 없이 복구를 묻는다
  }
}

// 복구 키와 함께 남긴 날짜. 꺼내면 지운다 (#904)
export function takeSocialRestoreDates(storage: KeyValueStorage): RestoreDates | null {
  const saved = storage.getItem(RESTORE_DATES_STORAGE_KEY);
  storage.removeItem(RESTORE_DATES_STORAGE_KEY);
  if (!saved) return null;
  try { return JSON.parse(saved) as RestoreDates; } catch { return null; }
}

export function takeSocialRestore(storage: KeyValueStorage): string | null {
  const restoreKey = storage.getItem(RESTORE_STORAGE_KEY);
  storage.removeItem(RESTORE_STORAGE_KEY);
  return restoreKey || null;
}

// 로그인 화면에 돌아갈 곳을 따로 주지 않았을 때 가는 곳 (AuthScreen의 returnTo 기본값)
const DEFAULT_RETURN_TO = "/home";

// 소셜 로그인 뒤 갈 곳. 볼 수 있는 반려동물(소유 + 가족으로 참여)이 하나도 없으면 첫 선택(/welcome)으로 보낸다 (고침 #626: 등록 직행 대신 두 선택).
// 소셜은 같은 버튼으로 가입과 로그인을 함께 해서 새 회원인지 알 수 없으므로 반려동물 유무로 정한다.
// 가족 초대(/family/join)처럼 특정 화면에서 로그인하러 왔으면 반려동물이 없어도 그 화면으로 돌려보낸다.
// 초대받은 새 회원은 아직 반려동물이 없어서, 등록 화면으로 보내면 초대 흐름이 끊긴다 (#442, #443 리뷰)
// 목록을 확인하지 못해도 로그인은 이미 끝났으므로 오류로 막지 않고 원래 가려던 곳으로 보낸다. 그곳의 공통 진입이 다시 확인한다 (#442, #626-S2)
export async function destinationAfterSocialLogin(
  listAccessiblePets: () => Promise<unknown[]>,
  returnTo: string,
  account?: Pick<Account, "role" | "demo">,
): Promise<string> {
  const adminDestination = account && adminLoginDestination(account, returnTo);
  if (adminDestination) return adminDestination;
  if (returnTo !== DEFAULT_RETURN_TO) return returnTo;
  try {
    const pets = await listAccessiblePets();
    return pets.length === 0 ? "/welcome" : returnTo;
  } catch {
    return returnTo;
  }
}

// 소셜 계정 연결 (#927). state는 화면이 만들지 않고 서버가 준 값을 쓴다. 서버가 회원·브라우저와 묶어 확인한다 (#109-R4).
// 콜백 화면은 이 탭에 남긴 연결 요청을 보고 로그인과 구분한다
const LINK_STORAGE_KEY = "pawmento.socialLink";

export function startSocialLink(input: { provider: SocialProvider; clientId: string; origin: string; state: string; storage: KeyValueStorage }): string {
  input.storage.setItem(LINK_STORAGE_KEY, JSON.stringify({ provider: input.provider, state: input.state }));
    // 반대로 그만둔 로그인 요청도 지워, 탭에는 마지막에 시작한 흐름 하나만 남긴다 (#949 리뷰)
  input.storage.removeItem(STORAGE_KEY);
  return authorizeUrl(input.provider, input.clientId, input.origin, input.state);
}

// 콜백에서 한 번만 부른다. 연결 요청이 있으면 맞든 틀리든 지운다. 연결 요청이 없으면 로그인 콜백이다
export function consumeSocialLink(input: { provider: SocialProvider; state: string | null; storage: KeyValueStorage }): "link" | "mismatch" | null {
  const raw = input.storage.getItem(LINK_STORAGE_KEY);
  if (!raw) return null;
  input.storage.removeItem(LINK_STORAGE_KEY);
  try {
    const stored = JSON.parse(raw) as { provider?: string; state?: string };
    return stored.provider === input.provider && !!input.state && stored.state === input.state ? "link" : "mismatch";
  } catch {
    return "mismatch";
  }
}

// 연결 결과 문구. 콜백이 남기고 내 계정 설정이 한 번 꺼내 보여 준다 (#927)
const LINK_RESULT_STORAGE_KEY = "pawmento.socialLinkResult";

export function rememberSocialLinkResult(storage: KeyValueStorage, message: string) {
  storage.setItem(LINK_RESULT_STORAGE_KEY, message);
}

export function takeSocialLinkResult(storage: KeyValueStorage): string | null {
  const message = storage.getItem(LINK_RESULT_STORAGE_KEY);
  storage.removeItem(LINK_RESULT_STORAGE_KEY);
  return message;
}
