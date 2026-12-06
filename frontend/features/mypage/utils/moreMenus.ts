export type MoreMenu = { href: string; label: string; icon: string };

// 더보기의 계정·서비스 메뉴. 정원 모드는 하단 지도 자리가 우체통이라 정보 지도 입구가 여기뿐이다 (#233-S2)
export function moreMenus(input: {
  admin: boolean;
  mode?: "ACTIVE" | "GARDEN";
}): MoreMenu[] {
  return [
    { href: "/account", label: "내 계정 설정", icon: "user" },
    { href: "/policies", label: "약관·정책", icon: "shield" },
    { href: "/notices", label: "공지사항", icon: "book" },
    { href: "/inquiry", label: "문의하기", icon: "mail" },
    ...(input.mode === "GARDEN"
      ? [{ href: "/places", label: "지도", icon: "map" }]
      : []),
    { href: "/settings", label: "앱 설치 안내", icon: "download" },
    ...(input.admin
      ? [{ href: "/admin/reports", label: "운영 관리", icon: "shield" }]
      : []),
  ];
}
