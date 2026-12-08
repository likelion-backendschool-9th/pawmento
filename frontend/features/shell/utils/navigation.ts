import { mobileNavLinks } from "./mobileNavigation.ts";

export type AppNavKey =
  "home" | "diary" | "community" | "places" | "mailbox" | "mypage";
export function activeNavigation(
  route: string,
  petId?: string,
): AppNavKey | null {
  const inRoute = (base: string) =>
    route === base || route.startsWith(base + "/");
  if (route === "/home") return "home";
  if (inRoute("/community")) return "community";
  if (inRoute("/places")) return "places";
  if (inRoute("/me")) return "mypage";
  if (!petId) return null;
  const base = `/pets/${petId}`;
  if (route === `${base}/garden` || route === base) return "home";
  if (inRoute(`${base}/garden/mailbox`) || inRoute(`${base}/garden/postcards`))
    return "mailbox";
  if (
    ["diary", "calendar", "map", "questions", "media", "records", "timeline"].some((p) =>
      inRoute(`${base}/${p}`),
    )
  )
    return "diary";
  return null;
}
// 화면 틀이 하단 메뉴에서 켤 칸과 본문 여백을 정한다.
// 산책하기(/map/walk)는 지도가 본문을 가득 채운다. 산책 기록(/map/walks)은 여백을 둔 기록 화면이다(#1007-S23).
// 산책은 정보 지도 기능이 아니라 홈에서 여는 기능이라 하단 "지도" 메뉴를 켜지 않는다(#1007-S26).
// 기억의 정원의 산책 기록은 다이어리 → 추억 지도 안의 칸이라 다이어리를 켠다
export function shellLayout(route: string, petId?: string, mode: string = "ACTIVE") {
  const walkScreen = /^\/pets\/[^/]+\/map\/walk\/?$/.test(route);
  const walkHistory = /^\/pets\/[^/]+\/map\/walks(?:\/|$)/.test(route);
  const base = activeNavigation(route, petId);
  const active = walkScreen || (walkHistory && mode !== "GARDEN") ? null : base;
  return { active, walkScreen, fillMap: base === "places" || walkScreen };
}
export function appNavigation(
  petId?: string,
  mode: "ACTIVE" | "GARDEN" = "ACTIVE",
) {
  const base = petId ? `/pets/${petId}` : null;
  const links = [
    {
      key: "diary",
      href: base ? `${base}/diary` : "/pets",
      label: "다이어리",
      icon: "book",
    },
    mode === "GARDEN"
      ? {
          key: "mailbox",
          href: base ? `${base}/garden/mailbox/new` : "/pets",
          label: "우체통",
          icon: "mail",
        }
      : { key: "places", href: "/places", label: "지도", icon: "map" },
    { key: "home", href: "/home", label: "홈", icon: "home" },
    { key: "community", href: "/community", label: "커뮤니티", icon: "comment" },
    { key: "mypage", href: "/me", label: "피드", icon: "user" },
  ] as const;
  return mobileNavLinks<(typeof links)[number]>(links.slice(0, 4), links[4]);
}
