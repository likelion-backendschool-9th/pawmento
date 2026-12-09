import assert from "node:assert/strict";
import test from "node:test";
import { managedPetBirthInfo } from "../features/pet/utils/managedPetBirthInfo.ts";

test("#253-S1 정확한 생일은 관리 카드 날짜 형식과 서버 나이로 표시한다", () => {
  const pet = { birthday: "2020-05-12", birthYear: 2020, birthMonth: 5, birthPrecision: "DAY" as const, ageByYear: 6 };
  assert.deepEqual(managedPetBirthInfo(pet), { value: "2020.05.12", age: "연도 기준 6살" });
});

test("#253-S2 연도만 있으면 출생 연도와 0살을 포함한 서버 나이를 표시한다", () => {
  const pet = { birthday: null, birthYear: 2020, birthMonth: null, birthPrecision: "YEAR" as const, ageByYear: 6 };
  assert.deepEqual(managedPetBirthInfo(pet), { value: "2020년", age: "연도 기준 6살" });
  assert.deepEqual(managedPetBirthInfo({ ...pet, birthYear: 2026, ageByYear: 0 }), {
    value: "2026년", age: "연도 기준 0살",
  });
});

test("#253-S3 출생 정보가 없으면 생일 미등록을 표시하고 서버 나이가 없으면 생략한다", () => {
  const pet = { birthday: null, birthYear: null, birthMonth: null, birthPrecision: null, ageByYear: null };
  assert.deepEqual(managedPetBirthInfo(pet), { value: "생일 미등록", age: null });
  assert.deepEqual(managedPetBirthInfo({ ...pet, birthday: "2020-05-12" }), {
    value: "2020.05.12", age: null,
  });
  assert.deepEqual(managedPetBirthInfo({ ...pet, birthYear: 2020 }), { value: "2020년", age: null });
});

test("#346-S6 연·월이 저장되면 관리 카드에 월까지 표시한다", () => {
  const pet = { birthday: null, birthYear: 2021, birthMonth: 4, birthPrecision: "MONTH" as const, ageByYear: 5 };
  assert.deepEqual(managedPetBirthInfo(pet), { value: "2021년 4월생", age: "연도 기준 5살" });
});
