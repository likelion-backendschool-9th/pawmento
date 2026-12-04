import test from "node:test";
import assert from "node:assert/strict";
import { confirmedPetKindInput, isPetKindCompositionCommit, type PetKindDraft } from "../features/pet/utils/petKindInput.ts";
import { petKindOptions } from "../features/pet/utils/petKindSearch.ts";

test("#85-S13 동물 종류는 표시 이름을 한 글자부터 검색하고 기본 후보를 중복 제시하지 않는다", () => {
  const all = petKindOptions("").options;
  assert.equal(all.length, 18);
  assert.equal(all.some(({ species }) => species === "CUSTOM"), false);
  assert.deepEqual(petKindOptions(" 도 ").options.map(({ label }) => label), ["고슴도치", "도마뱀", "도롱뇽", "도"]);
  assert.equal(petKindOptions("도마").options.filter(({ species }) => species === "LIZARD").length, 1);
  assert.deepEqual(petKindOptions("새").options, [{ label: "새", species: "BIRD" }]);
  assert.deepEqual(petKindOptions("물고기").options, [{ label: "물고기", species: "FISH" }]);
  assert.deepEqual(petKindOptions("BIRD").options.map(({ species }) => species), ["CUSTOM"]);
});

test("#516-S1 목록 밖 동물 종류는 입력한 이름으로 선택하고 잘못된 이름은 선택할 수 없다", () => {
  assert.deepEqual(petKindOptions(" 수달 "), {
    options: [{ label: "수달", species: "CUSTOM", customSpeciesName: "수달" }],
    noMatch: true,
  });
  for (const query of [" ", "수달\n", "수".repeat(101)]) {
    assert.equal(petKindOptions(query).options.some(({ species }) => species === "CUSTOM"), false);
  }
});

test("#85-S14 빈 종류, 선택하지 않은 검색어, 기존 값을 바꾸는 중인 입력은 제출할 수 없다", () => {
  const empty: PetKindDraft = { species: null };
  assert.equal(confirmedPetKindInput(empty, false), null);
  assert.equal(confirmedPetKindInput(empty, true), null);
  assert.equal(confirmedPetKindInput({ species: "DOG" }, true), null);
  const custom: PetKindDraft = { species: "CUSTOM", customSpeciesName: "저빌" };
  assert.deepEqual(confirmedPetKindInput(custom, false), custom);
  assert.deepEqual(confirmedPetKindInput({ species: "OTHER" }, false), { species: "OTHER" });
});

test("#614-S1 한글 입력을 마치는 Enter가 다시 전달되면 후보 선택에 사용하지 않는다", () => {
  // macOS Chrome에서는 뒤에 도착한 Enter가 조합 종료보다 이른 시각을 가질 수 있다.
  assert.equal(isPetKindCompositionCommit("Enter", 91.1, 100), true);
  assert.equal(isPetKindCompositionCommit("Enter", 100, 100), true);
  assert.equal(isPetKindCompositionCommit("Enter", 105, 100), true);
  assert.equal(isPetKindCompositionCommit("Enter", 150, 100), false);
  assert.equal(isPetKindCompositionCommit("Enter", 105, null), false);
  assert.equal(isPetKindCompositionCommit("ArrowDown", 105, 100), false);
  assert.equal(isPetKindCompositionCommit("Escape", 105, 100), false);
});
