type Pixel = { x: number; y: number };
type Anchor = Pixel & { region: { code: string; name: string } };
type Rect = { left: number; top: number; right: number; bottom: number };

const overlaps = (a: Rect, b: Rect) =>
  a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top;

export function layoutRegionLabels<T extends Anchor>(
  anchors: readonly T[], center: Pixel, selected?: string, province = false,
): { anchor: T; showName: boolean }[] {
  const distance = ({ x, y }: Pixel) => (x - center.x) ** 2 + (y - center.y) ** 2;
  const ordered = [...anchors].sort((a, b) =>
    Number(b.region.code === selected) - Number(a.region.code === selected) ||
    distance(a) - distance(b) || a.region.code.localeCompare(b.region.code),
  );
  const visible: { anchor: T; hit: Rect }[] = [];
  for (const anchor of ordered) {
    const width = province ? Math.max(44, 20 + anchor.region.name.length * 12) : 44;
    const hit = { left: anchor.x - 14, right: anchor.x - 14 + width, top: anchor.y - 22, bottom: anchor.y + 22 };
    if (!visible.some((item) => overlaps(hit, item.hit))) visible.push({ anchor, hit });
  }
  if (province) return visible.map(({ anchor }) => ({ anchor, showName: true }));
  const placedNames: Rect[] = [];
  return visible.map(({ anchor, hit }) => {
    const label = { ...hit, right: hit.left + Math.min(148, 49 + anchor.region.name.length * 11) };
    const showName = !visible.some((item) => item.anchor !== anchor && overlaps(label, item.hit)) &&
      !placedNames.some((placed) => overlaps(label, placed));
    if (showName) placedNames.push(label);
    return { anchor, showName };
  });
}
