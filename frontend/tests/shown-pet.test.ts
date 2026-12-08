import assert from "node:assert/strict";
import test from "node:test";
import type { ServerPet } from "../features/pet/types/ServerPet.ts";
import { shownPet } from "../features/pet/utils/shownPet.ts";

const garden = { id: "7", name: "콩이", mode: "GARDEN" } as ServerPet;

test("#1007-S25 같은 아이를 다시 확인하는 동안 마지막으로 확인한 아이(모드)를 그대로 보인다", () => {
  assert.equal(shownPet({ status: "loading", pet: null, requestedId: "7" }, garden), garden);
  assert.equal(shownPet({ status: "ready", pet: garden, requestedId: "7" }, null), garden);
});

test("#1007-S25 다른 아이를 확인하거나 접근을 잃으면 이전 아이를 보이지 않는다", () => {
  assert.equal(shownPet({ status: "loading", pet: null, requestedId: "8" }, garden), null);
  assert.equal(shownPet({ status: "forbidden", pet: null, requestedId: "7" }, garden), null);
  assert.equal(shownPet({ status: "session-lost", pet: null, requestedId: "7" }, garden), null);
  assert.equal(shownPet({ status: "loading", pet: null, requestedId: "7" }, null), null);
});
