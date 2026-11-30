export type Pet = {
  id: string;
  ownerId?: string;
  accessRole?: "OWNER" | "EDITOR" | "VIEWER";
  name: string;
  species: "DOG" | "CAT" | "OTHER";
  // 데모에서 OTHER의 세부 동물 종류를 표시한다. 서버 species는 기존 세 종류를 쓴다.
  speciesDetail?: string;
  breed: string;
  birthday: string;
  // 데모 전용 부분 출생 정보(YYYY 또는 YYYY-MM). 서버 birthday에는 전송하지 않는다.
  birthDatePreview?: string;
  photoUrl: string;
  mode: "ACTIVE" | "GARDEN";
};
export type PetInput = Pick<
  Pet,
  "name" | "species" | "speciesDetail" | "breed" | "birthday" | "birthDatePreview" | "photoUrl"
>;
