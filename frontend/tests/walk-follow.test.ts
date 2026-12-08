import assert from "node:assert/strict";
import test from "node:test";
import { followAfter, INITIAL_FOLLOWING } from "../features/map/utils/walkFollow.ts";

test("#1007-S3 처음은 따라가고, 사용자가 움직이면 멈추고, 버튼을 누르면 다시 따라간다", () => {
  assert.equal(INITIAL_FOLLOWING, true);
  const stopped = followAfter(INITIAL_FOLLOWING, "userMove");
  assert.equal(stopped, false);
  assert.equal(followAfter(stopped, "locate"), true);
});

test("#1007-S3 코드가 옮긴 지도는 사용자가 움직인 것으로 보지 않는다", () => {
  assert.equal(followAfter(true, "codeMove"), true);
  assert.equal(followAfter(false, "codeMove"), false);
});
