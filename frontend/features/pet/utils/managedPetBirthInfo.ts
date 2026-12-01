import { formatDate } from "../../../lib/date.ts";
import type { ManagedPet } from "../types/ManagedPet.ts";

type BirthFields = Pick<ManagedPet, "birthday" | "birthYear" | "birthMonth" | "birthPrecision" | "ageByYear">;

export function managedPetBirthInfo(
  { birthday, birthYear, birthMonth, birthPrecision, ageByYear }: BirthFields,
  compactDate = false,
) {
  let label = "생일";
  let value = "—";

  if (birthday) {
    value = compactDate
      ? formatDate(birthday, { month: "numeric", day: "numeric" }).replace(/\.$/, "")
      : formatDate(birthday);
  } else if (birthYear !== null) {
    if (birthPrecision === "MONTH" && birthMonth !== null) {
      label = "출생 연월";
      value = `${birthYear}년 ${birthMonth}월생`;
    } else {
      label = "출생 연도";
      value = `${birthYear}년`;
    }
  }

  const age = value !== "—" && ageByYear !== null ? `연도 기준 ${ageByYear}살` : null;
  return { value, label, age };
}
