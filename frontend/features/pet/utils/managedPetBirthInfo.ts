import { formatDate } from "../../../lib/date.ts";
import type { ManagedPet } from "../types/ManagedPet.ts";

type BirthFields = Pick<ManagedPet, "birthday" | "birthYear" | "ageByYear">;

export function managedPetBirthInfo({ birthday, birthYear, ageByYear }: BirthFields, compactDate = false) {
  const yearOnly = !birthday && birthYear !== null;
  let value = yearOnly ? `${birthYear}년` : "—";
  if (birthday) {
    value = compactDate
      ? formatDate(birthday, { month: "numeric", day: "numeric" }).replace(/\.$/, "")
      : formatDate(birthday);
  }

  return {
    value,
    label: yearOnly ? "출생 연도" : "생일",
    age: value !== "—" && ageByYear !== null ? `연도 기준 ${ageByYear}살` : null,
  };
}
