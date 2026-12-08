import test from "node:test";
import assert from "node:assert/strict";
import { previewPermissionAction } from "../features/map/utils/walkPreview.ts";

test("#733-S4 준비 화면은 처음 열 때 아직 묻지 않은 권한이나 권한 조회가 안 되는 브라우저에서도 위치를 요청한다", () => {
  assert.equal(previewPermissionAction("granted", true), "request");
  assert.equal(previewPermissionAction("prompt", true), "request");
  assert.equal(previewPermissionAction(undefined, true), "request");
  assert.equal(previewPermissionAction("denied", true), "unavailable");
});

test("#733-S4 권한이 바뀌면 허용일 때만 다시 요청하고, 철회되면 대기 중인 요청 대신 상태를 보여 준다", () => {
  assert.equal(previewPermissionAction("granted", false), "request");
  assert.equal(previewPermissionAction("denied", false), "unavailable");
  assert.equal(previewPermissionAction("prompt", false), "permission");
});
