type WalkShareSummary = { date: string; distance: string; duration: string };

export async function createWalkShareCard({ date, distance, duration }: WalkShareSummary) {
  const canvas = document.createElement("canvas");
  canvas.width = 960;
  canvas.height = 640;
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Canvas unavailable");

  context.fillStyle = "#fffaf2";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.fillStyle = "#e8efcf";
  context.beginPath();
  context.roundRect(56, 250, 848, 268, 44);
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

  context.textAlign = "center";
  context.fillStyle = "#547614";
  context.font = `750 64px ${font}`;
  context.fillText(distance, 272, 384, 320);
  context.fillStyle = "#303131";
  context.fillText(duration, 688, 384, 320);
  context.font = `600 30px ${font}`;
  context.fillText("걸은 거리", 272, 442);
  context.fillText("산책 시간", 688, 442);
  context.beginPath();
  context.moveTo(480, 320);
  context.lineTo(480, 456);
  context.strokeStyle = "#b9c99e";
  context.lineWidth = 2;
  context.stroke();

  const blob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((result) => result ? resolve(result) : reject(new Error("PNG unavailable")), "image/png");
  });
  return new File([blob], "pawmento-walk.png", { type: "image/png" });
}
