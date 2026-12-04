import type { SearchArea } from "../types/Place";

export function searchAreaDetails(area: SearchArea) {
  if (area.type === "REGION") return { locality: area.description, lines: [] };
  const [first = "", ...rest] = area.description.split(" · ");
  // 역 카탈로그는 주소 뒤에 노선을 둔다. 주소가 없는 행은 노선명부터 시작한다.
  const startsWithLine = /(?:선|철도|경전철|호선)$/.test(first) || first === "에버라인" || first === "의정부";
  return startsWithLine
    ? { locality: "", lines: [first, ...rest].filter(Boolean) }
    : { locality: first, lines: rest.filter(Boolean) };
}

// 서울시 노선별 색상표의 RGB. 원본 카탈로그의 노선명 변형은 같은 색으로 표시한다.
// https://news.seoul.go.kr/culture/archives/522224
const LINE_COLORS: Readonly<Record<string, string>> = {
  "1호선": "#004a85",
  "2호선": "#00a23f",
  "3호선": "#ed6c00",
  "4호선": "#009bce",
  "5호선": "#794698",
  "6호선": "#7c4932",
  "7호선": "#6e7e31",
  "8호선": "#d11d70",
  "9호선": "#a49d87",
  경의중앙선: "#6ac2b3",
  공항철도: "#0079ac",
  신분당선: "#b81b30",
  수인분당선: "#eca300",
  에버라인: "#44a436",
};

const LINE_ALIASES: Readonly<Record<string, string>> = {
  인천국제공항선: "공항철도",
  분당선: "수인분당선",
  수인선: "수인분당선",
};

export function stationLineColors(line: string) {
  const name = line.replace(/[\s·]/g, "").replace(/^(?:서울도시철도|수도권도시철도|수도권광역철도|도시철도)(?=[1-9]호선$)/, "");
  const color = LINE_COLORS[LINE_ALIASES[name] ?? name];
  if (!color) return undefined;
  const channels = [1, 3, 5].map((index) => {
    const srgb = Number.parseInt(color.slice(index, index + 2), 16) / 255;
    return srgb <= 0.04045 ? srgb / 12.92 : ((srgb + 0.055) / 1.055) ** 2.4;
  });
  const luminance = 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
  return { backgroundColor: color, color: luminance > 0.179 ? "#000" : "#fff" };
}
