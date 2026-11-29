import assert from "node:assert/strict";
import test from "node:test";
import { managedPetBirthInfo } from "../features/pet/utils/managedPetBirthInfo.ts";

test("#253-S1 정확한 생일은 화면별 기존 날짜 형식과 서버 나이로 표시한다", () => {
  const pet = { birthday: "2020-05-12", birthYear: 2020, ageByYear: 6 };
  assert.deepEqual(managedPetBirthInfo(pet, true), {
    value: "5. 12", label: "생일", age: "연도 기준 6살",
  });
  assert.deepEqual(managedPetBirthInfo(pet), {
    value: "5월 12일 화요일", label: "생일", age: "연도 기준 6살",
  });
});

test("#253-S2 연도만 있으면 출생 연도와 0살을 포함한 서버 나이를 표시한다", () => {
  for (const compactDate of [true, false]) {
    assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: 2026, ageByYear: 0 }, compactDate), {
      value: "2026년", label: "출생 연도", age: "연도 기준 0살",
    });
  }
});

test("#253-S3 출생 정보가 없으면 빈 값을 표시하고 서버 나이가 없으면 생략한다", () => {
  assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: null, ageByYear: null }), {
    value: "—", label: "생일", age: null,
  });
  assert.equal(managedPetBirthInfo({ birthday: "2020-05-12", birthYear: 2020, ageByYear: null }).age, null);
  assert.deepEqual(managedPetBirthInfo({ birthday: null, birthYear: 2020, ageByYear: null }), {
    value: "2020년", label: "출생 연도", age: null,
  });
});
