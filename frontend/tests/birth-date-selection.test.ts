import test from "node:test";
import assert from "node:assert/strict";
import { validBirthSelection, birthSelectionLabel } from "../features/pet/utils/birthDateSelection.ts";
import { emptyWorkspace } from "../features/shell/types/workspace.ts";
import { readWorkspaceSnapshot } from "../mocks/handlers/workspaceStorage.ts";
import { validatePet } from "../mocks/handlers/workspaceUseCases.ts";

test("#233-S9 [경계] 아는 연·월·일만 표시하고 데모에 보관하며 모르는 날짜를 채우지 않는다", () => {
  const max = "2026-11-30";
  for (const value of ["2021", "2021-04", "2021-04-12", "2024-02-29", "2026", "2026-11"])
    assert.equal(validBirthSelection(value, max), true, value);
  for (const value of ["", "2027", "2026-12", "2026-12-01", "2021-13", "2021-00", "2021-02-29", "1899", "2021-4", "2021-04-00"])
    assert.equal(validBirthSelection(value, max), false, value);
  assert.equal(birthSelectionLabel("2021"), "2021년생");
  assert.equal(birthSelectionLabel("2021-04"), "2021년 4월생");
  assert.equal(birthSelectionLabel("2021-04-12"), "2021년 4월 12일");
  const pet = { id: "test", name: "보리", species: "DOG" as const, mode: "ACTIVE" as const, breed: "", birthday: "", photoUrl: "", birthDatePreview: "2021-04" };
  validatePet(pet);
  const state = emptyWorkspace(); state.pets.push(pet);
  const restored = readWorkspaceSnapshot({ schemaVersion: 2, state });
  assert.equal(restored.pets[0].birthday, "");
  assert.equal(restored.pets[0].birthDatePreview, "2021-04");
  assert.throws(() => validatePet({ ...pet, birthday: "2021-04-01" }), /출생 정보/);
  assert.throws(() => readWorkspaceSnapshot({ schemaVersion: 2, state: { ...state, pets: [{ ...pet, birthDatePreview: "2021-99" }] } }));
});
