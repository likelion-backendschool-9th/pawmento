import type { Credentials } from "../types/account.ts";

// 입력 중 바로 보여주는 형식 확인이다. 서버의 최종 검증을 대신하지 않는다.
export function validateCredentials(input: Credentials) {
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(input.email.trim()))
    throw Error("이메일 주소를 확인해 주세요.");
  if (input.password.length < 8 || input.password.length > 72)
    throw Error("비밀번호는 8~72자로 입력해 주세요.");
}

// 새로 정하는 비밀번호의 규칙. 가입과 비밀번호 재설정에만 쓴다.
// 이미 가입한 회원의 로그인은 예전 규칙의 비밀번호로도 되도록 validateCredentials(길이)만 본다 (12/9 QA)
export const NEW_PASSWORD_RULE = "비밀번호는 영문 대문자·소문자·숫자·특수문자를 포함해 8자 이상으로 입력해 주세요.";

export function validateNewPassword(password: string) {
  const complete = /[a-z]/.test(password) && /[A-Z]/.test(password) && /\d/.test(password)
    && /[^A-Za-z0-9\s]/.test(password);
  if (!complete) throw Error(NEW_PASSWORD_RULE);
}

// 운영자로 오해할 수 있는 단어. 서버 Member의 RESERVED_NICKNAME_WORDS와 같다 (#450)
const RESERVED_NICKNAME_WORDS = ["관리자", "운영자", "운영팀", "포멘토", "pawmento", "admin"];
// 한글 채움 문자. 서버 Member의 HANGUL_FILLERS와 같다 (#450)
const HANGUL_FILLERS = /[\u115F\u1160\u3164\uFFA0]/u;

// 서버(Member.requireNickname)와 같은 규칙과 문구로 미리 안내한다 (#52, #450)
export function validateNickname(nickname: string) {
  const trimmed = nickname.trim();
  if (!trimmed || trimmed.length > 20)
    throw Error("닉네임은 1~20자로 입력해 주세요.");
  // 전각 글자(ＡＤＭＩＮ, ＃)를 보통 글자로 맞춘다. 전각 ＃와 작은 ﹟도 #가 된다
  const normalized = trimmed.normalize("NFKC");
  if (normalized.includes("#"))
    throw Error("닉네임에는 #을 쓸 수 없습니다.");
  // 서식 문자(Cf)는 trim 전 원본에서 본다. JS trim()은 U+FEFF를 지우지만 서버 strip()은 지우지 않기 때문이다.
  // 제어 문자(Cc)는 양쪽 모두 앞뒤에서 지우므로 trim 뒤에서 본다
  if (/\p{Cf}/u.test(nickname) || /\p{Cc}/u.test(trimmed) || HANGUL_FILLERS.test(nickname))
    throw Error("닉네임에 보이지 않는 문자는 쓸 수 없습니다.");
  // 모든 띄어쓰기와 결합 문자(U+FE0F 같은 표시 선택자)를 지우고 소문자로 바꿔 비교한다
  const compact = normalized.replace(/[\s\p{Z}\p{M}]/gu, "").toLowerCase();
  if (RESERVED_NICKNAME_WORDS.some((word) => compact.includes(word)))
    throw Error("운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다.");
}

export function normalizeEmail(email: string) {
  return email.trim().toLowerCase();
}
