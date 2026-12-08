// 산책 공유 카드의 지도 바탕(#979-R5). 서버가 고른 중심·확대 단계로 받은 정적 지도 위에 경로를 같은 자리에 겹친다.
// 투영은 서버(ShareMapFrame.java)와 같은 웹 메르카토르(256px 타일) 식이다.

export type ShareMapFrame = { latitude: number; longitude: number; level: number; width: number; height: number; scale: number };
export type ShareMap = { image: Blob; frame: ShareMapFrame };

// 지도를 못 받으면 3초 안에 포기하고 경로만 그린 카드로 공유한다(#979-S13)
export const SHARE_MAP_TIMEOUT_MS = 3000;

export function mercator(latitude: number, longitude: number) {
  const sin = Math.sin((latitude * Math.PI) / 180);
  return { x: (longitude + 180) / 360, y: 0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI) };
}

export function parseShareMapFrame(headers: Pick<Headers, "get">): ShareMapFrame | null {
  const center = headers.get("X-Map-Center")?.split(",").map(Number);
  const level = Number(headers.get("X-Map-Level"));
  const size = /^(\d+)x(\d+)@(\d+)$/.exec(headers.get("X-Map-Size") ?? "");
  if (!center || center.length !== 2 || !center.every(Number.isFinite) || !Number.isInteger(level) || !size) return null;
  return { latitude: center[0], longitude: center[1], level, width: Number(size[1]), height: Number(size[2]), scale: Number(size[3]) };
}

// 지도 이미지 안의 픽셀 위치(이미지 실제 크기 기준, 즉 논리 크기 × scale)
export function projectOnShareMap(point: { latitude: number; longitude: number }, frame: ShareMapFrame) {
  const world = 256 * 2 ** frame.level;
  const center = mercator(frame.latitude, frame.longitude);
  const at = mercator(point.latitude, point.longitude);
  return {
    x: ((at.x - center.x) * world + frame.width / 2) * frame.scale,
    y: ((at.y - center.y) * world + frame.height / 2) * frame.scale,
  };
}
