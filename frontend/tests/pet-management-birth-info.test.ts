import assert from "node:assert/strict";
import test from "node:test";
import { managedPetBirthInfo } from "../features/pet/utils/managedPetBirthInfo.ts";

test("#253-S1 정확한 생일은 화면별 기존 날짜 형식과 서버 나이로 표시한다", () => {
  const pet = { birthday: "2020-05-12", birthYear: 2020, birthMonth: 5, birthPrecision: "DAY" as const, ageByYear: 6 };
  assert.deepEqual(managedPetBirthInfo(pet, true), {
    value: "5. 12", label: "생일", age: "연도 기준 6살",
  });
  assert.deepEqual(managedPetBirthInfo(pet), {
    value: "5월 12일 화요일", label: "생일", age: "연도 기준 6살",
  });
});

test("#253-S2 연도만 있으면 출생 연도와 0살을 포함한 서버 나이를 표시한다", () => {
  for (const compactDate of [true, false]) {
    assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: 2026, birthMonth: null, birthPrecision: "YEAR", ageByYear: 0 }, compactDate), {
      value: "2026년", label: "출생 연도", age: "연도 기준 0살",
    });
  }
});

test("#253-S3 출생 정보가 없으면 빈 값을 표시하고 서버 나이가 없으면 생략한다", () => {
  assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: null, birthMonth: null, birthPrecision: null, ageByYear: null }), {
    value: "—", label: "생일", age: null,
  });
  assert.equal(managedPetBirthInfo({ birthday: "2020-05-12", birthYear: 2020, birthMonth: null, birthPrecision: null, ageByYear: null }).age, null);
  assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: 2020, birthMonth: null, birthPrecision: null, ageByYear: null }), {
    value: "2020년", label: "출생 연도", age: null,
  });
});

test("#346-S6 연·월이 저장되면 목록과 상세에서 월까지 표시한다", () => {
  const pet = { birthday: null, birthYear: 2021, birthMonth: 4, birthPrecision: "MONTH" as const, ageByYear: 5 };
  for (const compactDate of [true, false]) {
    assert.deepEqual(managedPetBirthInfo(pet, compactDate), {
      value: "2021년 4월생", label: "출생 연월", age: "연도 기준 5살",
    });
  }
});
