// 산책 사진 크게 보기에서 넘길 수 있는지와 넘긴 뒤의 위치(#967-S7). 처음과 끝에서 더 넘기지 않는다
export function canStepPhoto(index: number, delta: -1 | 1, count: number): boolean {
  const next = index + delta;
  return next >= 0 && next < count;
}

export function stepPhoto(index: number, delta: -1 | 1, count: number): number {
  return canStepPhoto(index, delta, count) ? index + delta : index;
}

// 옆으로 넘긴 거리(px)로 방향을 정한다. 짧게 움직이면 넘기지 않는다
export const SWIPE_MIN_PX = 40;
export function swipeDelta(startX: number, endX: number): -1 | 1 | 0 {
  const moved = endX - startX;
  if (Math.abs(moved) < SWIPE_MIN_PX) return 0;
  return moved < 0 ? 1 : -1;
}
