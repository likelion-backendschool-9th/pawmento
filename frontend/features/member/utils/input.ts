import type { Credentials } from "../types/account.ts";

// 입력 중 바로 보여주는 형식 확인이다. 서버의 최종 검증을 대신하지 않는다.
export function validateCredentials(input: Credentials) {
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(input.email.trim()))
    throw Error("이메일 주소를 확인해 주세요.");
  if (input.password.length < 8 || input.password.length > 72)
    throw Error("비밀번호는 8~72자로 입력해 주세요.");
}

// 운영자로 오해할 수 있는 단어. 서버 Member의 RESERVED_NICKNAME_WORDS와 같다 (#450)
const RESERVED_NICKNAME_WORDS = ["관리자", "운영자", "운영팀", "포멘토", "pawmento", "admin"];

// 서버(Member.requireNickname)와 같은 규칙과 문구로 미리 안내한다 (#52, #450)
export function validateNickname(nickname: string) {
  const trimmed = nickname.trim();
  if (!trimmed || trimmed.length > 20)
    throw Error("닉네임은 1~20자로 입력해 주세요.");
  if (trimmed.includes("#"))
    throw Error("닉네임에는 #을 쓸 수 없습니다.");
  // 제어 문자(Cc)와 서식 문자(Cf: 폭 없는 공백, 글자 방향을 바꾸는 문자)
  if (/[\p{Cc}\p{Cf}]/u.test(trimmed))
    throw Error("닉네임에 보이지 않는 문자는 쓸 수 없습니다.");
  // 전각 글자를 같은 모양으로 맞추고, 모든 띄어쓰기를 지우고, 소문자로 바꿔 비교한다
  const compact = trimmed.normalize("NFKC").replace(/[\s\p{Z}]/gu, "").toLowerCase();
  if (RESERVED_NICKNAME_WORDS.some((word) => compact.includes(word)))
    throw Error("운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다.");
}

export function normalizeEmail(email: string) {
  return email.trim().toLowerCase();
}
