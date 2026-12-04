// 약관 본문 데이터의 모양과 모든 약관이 함께 쓰는 운영자 정보 (#506 작업 순서 6)
// 본문을 바꾸면 서버 ConsentPolicy의 항목 버전도 같은 PR에서 올린다 (signup-consent.md Q2)

export type LegalBlock =
  | { kind: "paragraph"; text: string }
  | { kind: "list"; items: string[] }
  | { kind: "table"; head: string[]; rows: string[][] };

export type LegalSection = { title: string; blocks: LegalBlock[] };

export type LegalDocument = {
  title: string;
  version: number;
  announcedOn: string;
  effectiveOn: string;
  sections: LegalSection[];
};

// 문의는 팀 메일로 받고, 위치정보관리책임자는 따로 적는다
export const LEGAL_OPERATOR = "PawMento 팀";
export const LEGAL_CONTACT_EMAIL = "pawmentoteam@gmail.com";
export const LOCATION_INFO_MANAGER = { name: "장준영", email: "jangabc1@gmail.com" };
// 서버 호스팅 업체가 정해지면 이 값만 바꾼다(개인정보 처리 위탁으로 밝혀야 함)
export const LEGAL_HOSTING_PROVIDER = "서버 호스팅 업체(배포 전 확정)";
// 모든 기능을 갖춰 배포하는 날(발표일)로 맞춘다. 본문도 그날 기준으로 쓴다
export const LEGAL_EFFECTIVE_DATE = "2026-12-10";
