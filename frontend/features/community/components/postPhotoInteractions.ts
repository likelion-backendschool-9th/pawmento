export function photoDragStarted(x: number, y = 0): boolean {
  return Math.hypot(x, y) >= 8;
}

export function nearestPhotoIndex(offsets: readonly number[], position: number): number {
  let nearest = 0;
  for (let index = 1; index < offsets.length; index++) {
    if (Math.abs(offsets[index] - position) < Math.abs(offsets[nearest] - position)) nearest = index;
  }
  return nearest;
}

export function photoPositionText(index: number, count: number): string {
  return `${count}장 중 ${index + 1}번째 사진`;
}

export function photoMovedText(name: string, index: number): string {
  return `${name}, ${index + 1}번째로 이동했어요.`;
}
