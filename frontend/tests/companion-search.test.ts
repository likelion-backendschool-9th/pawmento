import test from "node:test";
import assert from "node:assert/strict";
import { companionOptions } from "../features/pet/utils/companionSearch.ts";

test("#233-S9 동물 종류는 표시 이름을 한 글자부터 검색하고 기본 후보를 중복 제시하지 않는다", () => {
  const all = companionOptions("").options;
  assert.equal(all.length, 18);
  assert.equal(all.some(({ species }) => species === "CUSTOM"), false);
  assert.deepEqual(companionOptions(" 도 ").options.map(({ label }) => label), ["고슴도치", "도마뱀", "도롱뇽", "도"]);
  assert.deepEqual(companionOptions("새").options, [{ label: "새", species: "BIRD" }]);
  assert.deepEqual(companionOptions("물고기").options, [{ label: "물고기", species: "FISH" }]);
  assert.deepEqual(companionOptions("BIRD").options.map(({ species }) => species), ["CUSTOM"]);
});

test("#233-S9 목록 밖 동물 종류는 입력한 이름으로 선택하고 잘못된 이름은 선택할 수 없다", () => {
  assert.deepEqual(companionOptions(" 수달 "), {
    options: [{ label: "수달", species: "CUSTOM", customSpeciesName: "수달" }],
    noMatch: true,
  });
  for (const query of [" ", "수달\n", "수".repeat(101)]) {
    assert.equal(companionOptions(query).options.some(({ species }) => species === "CUSTOM"), false);
  }
});
