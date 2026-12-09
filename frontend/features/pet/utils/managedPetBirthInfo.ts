import type { ManagedPet } from "../types/ManagedPet.ts";

type BirthFields = Pick<ManagedPet, "birthday" | "birthYear" | "birthMonth" | "birthPrecision" | "ageByYear">;

export function managedPetBirthInfo({ birthday, birthYear, birthMonth, birthPrecision, ageByYear }: BirthFields) {
  let value: string;
  if (birthday) {
    value = birthday.replaceAll("-", ".");
  } else if (birthYear === null) {
    return { value: "생일 미등록", age: null };
  } else {
    value = birthPrecision === "MONTH" && birthMonth !== null
      ? `${birthYear}년 ${birthMonth}월생`
      : `${birthYear}년`;
  }

  const age = ageByYear === null ? null : `연도 기준 ${ageByYear}살`;
  return { value, age };
}
