import type { WalkPoint } from "../types/Walk";
import type { WalkActivity } from "../utils/walkActivities";
import { fitPoints, routeSegments } from "../utils/walkRoutes";
import { fitsShareMapArea, projectOnShareMap, SHARE_MAP_AREA, type ShareMap } from "../utils/walkShareMap";

type WalkShareSummary = { date: string; distance: string; duration: string; points: readonly WalkPoint[]; activities: readonly WalkActivity[]; map?: ShareMap | null };

// 경로 칸. 지도 바탕(#979-R5)도 이 크기(848×560)로 받는다. 지도를 크게, 거리·시간 칸은 작게 둔다(#1007-S20)
const AREA = { x: 56, y: 250, ...SHARE_MAP_AREA, radius: 34 };
const METRICS_HEIGHT = 180;

export async function createWalkShareCard({ date, distance, duration, points, activities, map }: WalkShareSummary) {
  const canvas = document.createElement("canvas");
  canvas.width = 960;
  canvas.height = points.length ? 1070 : 486;
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Canvas unavailable");

  context.fillStyle = "#fffaf2";
  context.fillRect(0, 0, canvas.width, canvas.height);
  const metricsTop = points.length ? AREA.y + AREA.height + 24 : 250;
  context.fillStyle = "#e8efcf";
  context.beginPath();
  context.roundRect(56, metricsTop, 848, METRICS_HEIGHT, 36);
  context.fill();

  const font = 'system-ui, "Malgun Gothic", sans-serif';
  context.fillStyle = "#567328";
  context.font = `700 26px ${font}`;
  context.fillText("PawMento", 64, 80);
  context.fillStyle = "#303131";
  context.font = `750 58px ${font}`;
  context.fillText("산책 기록", 64, 160);
  context.font = `500 30px ${font}`;
  context.fillText(date, 66, 210, 826);

  if (points.length) {
    // 크기가 다른 지도(이전 서버의 848×334 등)는 경로와 자리가 맞지 않아 쓰지 않는다(#1007-S21)
    const usable = map && fitsShareMapArea(map.frame) ? map : null;
    const background = usable ? await decode(usable.image) : null;
    drawRoute(context, points, activities, font, background && usable ? { image: background, map: usable } : null);
  }

  context.textAlign = "center";
  context.fillStyle = "#547614";
  context.font = `750 48px ${font}`;
  context.fillText(distance, 272, metricsTop + 88, 320);
  context.fillStyle = "#303131";
  context.fillText(duration, 688, metricsTop + 88, 320);
  context.font = `600 24px ${font}`;
  context.fillText("걸은 거리", 272, metricsTop + 134);
  context.fillText("산책 시간", 688, metricsTop + 134);
  context.beginPath();
  context.moveTo(480, metricsTop + 40);
  context.lineTo(480, metricsTop + 140);
  context.strokeStyle = "#b9c99e";
  context.lineWidth = 2;
  context.stroke();

  const blob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((result) => result ? resolve(result) : reject(new Error("PNG unavailable")), "image/png");
  });
  return new File([blob], "pawmento-walk.png", { type: "image/png" });
}

async function decode(image: Blob): Promise<CanvasImageSource | null> {
  try {
    return await createImageBitmap(image);
  } catch {
    return null;
  }
}

type Background = { image: CanvasImageSource; map: ShareMap };

function drawRoute(context: CanvasRenderingContext2D, points: readonly WalkPoint[], activities: readonly WalkActivity[], font: string, background: Background | null) {
  const photos = activities.filter(({ kind }) => kind === "photo");
  const all = [...points, ...photos.map(({ point }) => point)];
  // 지도 바탕이 있으면 지도의 실제 자리에, 없으면 칸에 맞춰 늘린 자리에 그린다(#979-S11, S13)
  const projected = background
    ? all.map((point) => {
      const at = projectOnShareMap(point, background.map.frame);
      return { ...("breakBefore" in point && point.breakBefore ? { breakBefore: true } : {}), x: AREA.x + at.x, y: AREA.y + at.y };
    })
    : fitPoints(all).map((point) => ({ ...point, x: 480 + (point.x - 50) * 4.8, y: AREA.y + AREA.height / 2 + (point.y - 50) * 4.8 }));
  const path = projected.slice(0, points.length);
  const x = (value: number) => value;
  const y = (value: number) => value;

  context.save();
  context.beginPath();
  context.roundRect(AREA.x, AREA.y, AREA.width, AREA.height, AREA.radius);
  if (background) {
    context.save();
    context.clip();
    context.drawImage(background.image, AREA.x, AREA.y, AREA.width, AREA.height);
    context.restore();
    // 지도 위에서도 읽히게 제목에 바탕을 깐다. 아래쪽 네이버 표기는 가리지 않는다
    context.fillStyle = "rgba(255, 250, 242, 0.92)";
    context.beginPath();
    context.roundRect(AREA.x + 18, AREA.y + 16, 140, 44, 22);
    context.fill();
  } else {
    context.fillStyle = "#f0f2e7";
    context.fill();
  }
  context.fillStyle = "#526345";
  context.font = `600 24px ${font}`;
  context.fillText("걸은 경로", 86, 296);

  context.lineJoin = "round";
  context.lineCap = "round";
  // 지도 위에서는 경로 밑에 흰 테두리를 깔아 길·건물 색과 섞이지 않게 한다
  if (background) {
    for (const { points: segment, gap } of routeSegments(path)) {
      if (gap) continue;
      context.beginPath();
      segment.forEach((point, index) => {
        if (index === 0) context.moveTo(x(point.x), y(point.y));
        else context.lineTo(x(point.x), y(point.y));
      });
      context.strokeStyle = "#fffaf2";
      context.lineWidth = 15;
      context.stroke();
    }
  }
  for (const { points: segment, gap } of routeSegments(path)) {
    context.beginPath();
    segment.forEach((point, index) => {
      if (index === 0) context.moveTo(x(point.x), y(point.y));
      else context.lineTo(x(point.x), y(point.y));
    });
    context.setLineDash(gap ? [6, 10] : []);
    context.strokeStyle = gap ? "#7b866f" : "#567328";
    context.lineWidth = gap ? 4 : 9;
    context.stroke();
  }
  context.setLineDash([]);
  const dot = (point: { x: number; y: number }, radius: number, fill: string) => {
    context.beginPath();
    context.arc(x(point.x), y(point.y), radius, 0, Math.PI * 2);
    context.fillStyle = fill;
    context.fill();
    context.strokeStyle = "#fffaf2";
    context.lineWidth = 3;
    context.stroke();
  };
  dot(path[0], 8, "#74934e");
  dot(path[path.length - 1], 9, "#39452f");
  for (const point of projected.slice(points.length)) {
    dot(point, 15, "#39452f");
    const cx = x(point.x);
    const cy = y(point.y);
    context.beginPath();
    context.roundRect(cx - 8, cy - 5, 16, 11, 2);
    context.moveTo(cx - 4, cy - 5);
    context.lineTo(cx - 2, cy - 8);
    context.lineTo(cx + 2, cy - 8);
    context.lineTo(cx + 4, cy - 5);
    context.moveTo(cx + 3, cy);
    context.arc(cx, cy, 3, 0, Math.PI * 2);
    context.lineWidth = 1.6;
    context.stroke();
  }
  context.restore();
}
