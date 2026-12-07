import test from "node:test";
import assert from "node:assert/strict";
import { locationWithdrawalMailto } from "../features/mypage/utils/locationWithdrawalMail.ts";

test("#828-S6 위치정보 동의 철회 메일은 문의처로 가고, 체크한 대로 저장된 위치 삭제 요청 여부와 가입 이메일로 보내라는 안내·처리 기한이 채워진다", () => {
  for (const erase of [true, false]) {
    const url = new URL(locationWithdrawalMailto("team@example.com", erase));
    const body = url.searchParams.get("body") ?? "";
    assert.equal(url.protocol, "mailto:", `erase=${erase}`);
    assert.equal(url.pathname, "team@example.com", `erase=${erase}`);
    assert.match(
      url.searchParams.get("subject") ?? "",
      /위치정보 동의 철회/,
      `erase=${erase}`,
    );
    assert.match(
      body,
      erase ? /저장된 위치 삭제: 요청함/ : /저장된 위치 삭제: 요청하지 않음/,
      `erase=${erase}`,
    );
    assert.match(body, /가입한 이메일 주소로 보내 주세요/, `erase=${erase}`);
    assert.match(body, /10일 안에 처리/, `erase=${erase}`);
  }
});
