import assert from "node:assert/strict";
import test from "node:test";
import { isMine } from "../features/community/utils/ownership.ts";

test("#859-S4 [권한] 작성자 번호가 로그인한 회원 번호와 같을 때만 내 글·댓글로 판정한다", () => {
  const accountId = "3";

  assert.equal(isMine("3", accountId), true);
  assert.equal(isMine("5", accountId), false);
  assert.equal(isMine(null, accountId), false);
  assert.equal(isMine(undefined, accountId), false);
  assert.equal(isMine("3"), false);
  assert.equal(isMine(null, null), false);
  assert.equal(isMine(undefined, undefined), false);
  assert.equal(isMine("", ""), false);
});
