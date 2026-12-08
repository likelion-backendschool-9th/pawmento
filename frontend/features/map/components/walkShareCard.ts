import type { WalkPoint } from "../types/Walk";
import type { WalkActivity } from "../utils/walkActivities";
import { fitPoints, routeSegments } from "../utils/walkRoutes";

type WalkShareSummary = { date: string; distance: string; duration: string; points: readonly WalkPoint[]; activities: readonly WalkActivity[] };

export async function createWalkShareCard({ date, distance, duration, points, activities }: WalkShareSummary) {
  const canvas = document.createElement("canvas");
  canvas.width = 960;
  canvas.height = points.length ? 930 : 576;
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Canvas unavailable");

  context.fillStyle = "#fffaf2";
  context.fillRect(0, 0, canvas.width, canvas.height);
  const metricsTop = points.length ? 608 : 250;
  context.fillStyle = "#e8efcf";
  context.beginPath();
  context.roundRect(56, metricsTop, 848, 268, 44);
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

  if (points.length) drawRoute(context, points, activities, font);

  context.textAlign = "center";
  context.fillStyle = "#547614";
  context.font = `750 64px ${font}`;
  context.fillText(distance, 272, metricsTop + 134, 320);
  context.fillStyle = "#303131";
  context.fillText(duration, 688, metricsTop + 134, 320);
  context.font = `600 30px ${font}`;
  context.fillText("걸은 거리", 272, metricsTop + 192);
  context.fillText("산책 시간", 688, metricsTop + 192);
  context.beginPath();
  context.moveTo(480, metricsTop + 70);
  context.lineTo(480, metricsTop + 206);
  context.strokeStyle = "#b9c99e";
  context.lineWidth = 2;
  context.stroke();

  const blob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((result) => result ? resolve(result) : reject(new Error("PNG unavailable")), "image/png");
  });
  return new File([blob], "pawmento-walk.png", { type: "image/png" });
}

function drawRoute(context: CanvasRenderingContext2D, points: readonly WalkPoint[], activities: readonly WalkActivity[], font: string) {
  const photos = activities.filter(({ kind }) => kind === "photo");
  const projected = fitPoints([...points, ...photos.map(({ point }) => point)]);
  const path = projected.slice(0, points.length);
  const x = (value: number) => 480 + (value - 50) * 3.5;
  const y = (value: number) => 422 + (value - 50) * 3.5;

  context.save();
  context.fillStyle = "#f0f2e7";
  context.beginPath();
  context.roundRect(56, 250, 848, 334, 34);
  context.fill();
  context.fillStyle = "#526345";
  context.font = `600 24px ${font}`;
  context.fillText("걸은 경로", 86, 296);

  context.lineJoin = "round";
  context.lineCap = "round";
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
