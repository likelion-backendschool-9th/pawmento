import type { SheetSize } from "./sheetState.ts";

export const SHEET_DRAG_THRESHOLD = 6;

export function sheetDragHeights(dockHeight: number, smallHeight: number): Record<SheetSize, number> {
  const full = Math.max(0, dockHeight - 108);
  const half = Math.min(dockHeight * 0.55, full);
  return { hidden: 0, small: Math.min(smallHeight, half), half, full };
}

// 위쪽으로 움직일수록 높이가 늘어난다. 최근 속도를 최대 96px만 반영해
// 빠르게 놓았을 때도 화면에서 크게 벗어난 크기로 튀지 않게 한다.
export function snapSheetSize(
  heights: Record<SheetSize, number>,
  height: number,
  velocity: number,
  from: Exclude<SheetSize, "hidden">,
  direction: number,
): SheetSize {
  const sizes: SheetSize[] = ["hidden", "small", "half", "full"];
  const fromIndex = sizes.indexOf(from);
  const projected = height + Math.max(-96, Math.min(96, velocity * 160));
  return sizes.reduce<SheetSize>((best, candidate) => {
    const distance = Math.abs(heights[candidate] - projected);
    const bestDistance = Math.abs(heights[best] - projected);
    if (Math.abs(distance - bestDistance) > 0.01) return distance < bestDistance ? candidate : best;
    if (heights[candidate] === heights[best]) {
      return Math.abs(sizes.indexOf(candidate) - fromIndex) < Math.abs(sizes.indexOf(best) - fromIndex)
        ? candidate : best;
    }
    const followsDrag = direction > 0 ? heights[candidate] > heights[best] : heights[candidate] < heights[best];
    return followsDrag ? candidate : best;
  }, from);
}
