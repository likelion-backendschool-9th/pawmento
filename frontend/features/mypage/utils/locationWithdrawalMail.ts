// 위치정보 동의 철회를 메일로 요청하는 양식 (#828-S6, 위치정보 이용약관 제8조 ①·④).
// 운영자는 보낸 주소가 가입 이메일인지 확인하고, "저장된 위치 삭제" 줄로 전체 철회 여부를 정한다
export const LOCATION_WITHDRAWAL_DAYS = 10;

export function locationWithdrawalMailto(
  contactEmail: string,
  eraseStoredLocations: boolean,
): string {
  const subject = "[PawMento · 위치정보 동의 철회] 철회 요청";
  const body = [
    "위치정보 이용 동의 철회를 요청합니다.",
    "",
    "- 가입 이메일: 이 메일을 보내는 주소",
    "- 닉네임#태그(선택): ",
    `- 저장된 위치 삭제: ${eraseStoredLocations ? "요청함" : "요청하지 않음"}`,
    "",
    "안내",
    "- 가입한 이메일 주소로 보내 주세요. 다른 주소로 보내면 본인 확인을 위해 가입 이메일로 다시 요청드려요.",
    `- 받은 날부터 ${LOCATION_WITHDRAWAL_DAYS}일 안에 처리하고 이 메일로 알려 드려요.`,
    "- 철회하면 산책 기록, 다이어리 위치, 내 위치 같은 위치 기능만 쓸 수 없고 다른 기능은 그대로 쓸 수 있어요.",
    "- 저장된 위치 삭제를 요청하면 다이어리와 사진의 위치·장소 이름과 산책 기록을 지워요. 다이어리 글과 사진은 남아요.",
  ].join("\n");
  return `mailto:${contactEmail}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
}
