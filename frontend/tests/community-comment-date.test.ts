import assert from "node:assert/strict";
import test from "node:test";
import { formatCommentDate } from "../features/community/utils/commentDate.ts";

test("#1091-S1 댓글 작성일은 올해면 월·일을, 다른 해면 연·월·일을 보여 준다", () => {
  const today = new Date(2026, 11, 10);

  assert.equal(formatCommentDate("2026-05-14T12:00:00", today), "5. 14.");
  assert.equal(formatCommentDate("2025-05-14T12:00:00", today), "2025. 5. 14.");
});
