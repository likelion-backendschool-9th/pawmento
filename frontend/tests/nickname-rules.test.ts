import assert from "node:assert/strict";
import test from "node:test";
import { validateNickname } from "../features/member/utils/input.ts";

// 시나리오는 docs/member/account-tag.md의 5. 닉네임 규칙(#450)에 있다. 서버 Member.requireNickname과 같은 규칙·문구인지 본다

test("#450-S5 회원가입·닉네임 변경 화면은 #, 보이지 않는 문자, 운영자 사칭 단어를 서버와 같은 문구로 미리 막는다", () => {
  const cases: Array<[string, string]> = [
    ["다윗#0427", "닉네임에는 #을 쓸 수 없습니다."],
    ["다​윗", "닉네임에 보이지 않는 문자는 쓸 수 없습니다."],
    ["다윗‮7240", "닉네임에 보이지 않는 문자는 쓸 수 없습니다."],
    ["다\n윗", "닉네임에 보이지 않는 문자는 쓸 수 없습니다."],
    ["포멘토 운영팀", "운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다."],
    ["관　리자", "운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다."],
    ["ＡＤＭＩＮ", "운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다."],
  ];
  for (const [nickname, message] of cases) {
    assert.throws(() => validateNickname(nickname), { message }, `nickname=${JSON.stringify(nickname)}`);
  }
  // 규칙에 걸리지 않는 이름과 길이 규칙은 그대로다
  assert.doesNotThrow(() => validateNickname(" 보리 보호자 🐶 "));
  assert.throws(() => validateNickname("가".repeat(21)), { message: "닉네임은 1~20자로 입력해 주세요." });
});

test("#450-S5 [보안] 화면도 전각 ＃, 한글 채움 문자, 결합 문자 우회를 서버와 같은 문구로 막는다", () => {
  const cases: Array<[string, string]> = [
    ["다윗＃0427", "닉네임에는 #을 쓸 수 없습니다."],
    ["다윗﹟0427", "닉네임에는 #을 쓸 수 없습니다."],
    ["ㅤ", "닉네임에 보이지 않는 문자는 쓸 수 없습니다."],
    ["관ㅤ리자", "닉네임에 보이지 않는 문자는 쓸 수 없습니다."],
    ["관️리자", "운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다."],
  ];
  for (const [nickname, message] of cases) {
    assert.throws(() => validateNickname(nickname), { message }, `nickname=${JSON.stringify(nickname)}`);
  }
  assert.doesNotThrow(() => validateNickname("보리❤️"));
});

test("#450-S5 [경계] 앞뒤 공백 처리를 서버 strip()과 맞춘다", () => {
  // JS trim()은 U+FEFF를 지우지만 서버는 지우지 않아 400이므로 화면도 막는다
  assert.throws(() => validateNickname("﻿다윗"), { message: "닉네임에 보이지 않는 문자는 쓸 수 없습니다." });
  // 끝의 탭은 서버 strip()도 지우므로 화면도 통과시킨다
  assert.doesNotThrow(() => validateNickname("다윗\t"));
});
