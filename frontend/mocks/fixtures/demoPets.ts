import type { PetInput } from "../../features/pet/types/Pet";

// 프로필 선택 UI를 확인하는 기본 데모 계정 전용 샘플. 서버로 보내지 않는다.
export const demoPetSamples: (PetInput & { mode: "ACTIVE" | "GARDEN" })[] = [
  { name: "코코", species: "DOG", birthday: "2020-07-02", photoUrl: "reference:portrait", mode: "GARDEN" },
  { name: "두부", species: "DOG", birthday: "2022-02-14", photoUrl: "reference:sleeping", mode: "ACTIVE" },
  { name: "콩이", species: "DOG", birthday: "2023-06-10", photoUrl: "reference:running", mode: "ACTIVE" },
  { name: "몽이", species: "DOG", birthday: "2018-09-21", photoUrl: "reference:sunset", mode: "GARDEN" },
  { name: "구름", species: "DOG", birthday: "2024-03-08", photoUrl: "reference:portrait", mode: "ACTIVE" },
  { name: "호두", species: "DOG", birthday: "2021-10-05", photoUrl: "reference:sleeping", mode: "ACTIVE" },
  { name: "별이", species: "DOG", birthday: "2019-05-16", photoUrl: "reference:sunset", mode: "GARDEN" },
];

export const demoFamilyPetSample = {
  ownerId: "demo-pet-management-host",
  pet: { name: "밤이", species: "DOG", birthday: "2022-09-15", photoUrl: "reference:running" },
} satisfies { ownerId: string; pet: PetInput };
