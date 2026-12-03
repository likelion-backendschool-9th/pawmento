export type ScreenPin = { id: string; x: number; y: number; size: number };
export type PinGroup = { ids: string[]; x: number; y: number; size: number };

const CELL_SIZE = 56;
const GROUP_SIZE = 44;
// 겹침이 이어져도 원래 핀 전체의 가로·세로 범위는 제한한다.
const MAX_GROUP_SPAN = 96;

function fitClusterAxis(value: number, extent?: number): number {
  if (extent === undefined) return value;
  const inset = Math.min(GROUP_SIZE / 2, extent / 2);
  return Math.min(extent - inset, Math.max(inset, value));
}

// 각 단계에서 실제로 그릴 누름 영역을 비교한다. 합친 뒤 버튼이 커지거나
// 중심이 옮겨 생긴 겹침도 다음 단계에서 다시 검사한다.
export function clusterPins(
  pins: readonly ScreenPin[],
  selectedId?: string | null,
): PinGroup[] {
  const bounds = new Map(pins.map(({ id, x, y }) => [id, { left: x, right: x, top: y, bottom: y }]));
  let groups = [...pins].sort((a, b) => a.id.localeCompare(b.id))
    .map(({ id, x, y, size }) => ({ ids: [id], x, y, size }));
  while (groups.length > 1) {
    const roots = groups.map((_, index) => index);
    const extents = groups.map(({ ids }) => bounds.get(ids[0])!);
    const find = (index: number): number => {
      while (roots[index] !== index) {
        roots[index] = roots[roots[index]];
        index = roots[index];
      }
      return index;
    };
    const cells = new Map<string, number[]>();
    const maxSize = Math.max(...groups.map(({ size }) => size));
    let merged = false;
    groups.forEach((group, index) => {
      const reach = (group.size + maxSize) / 2;
      const minX = Math.floor((group.x - reach) / CELL_SIZE);
      const maxX = Math.floor((group.x + reach) / CELL_SIZE);
      const minY = Math.floor((group.y - reach) / CELL_SIZE);
      const maxY = Math.floor((group.y + reach) / CELL_SIZE);
      for (let x = minX; x <= maxX; x++) {
        for (let y = minY; y <= maxY; y++) {
          for (const otherIndex of cells.get(`${x},${y}`) ?? []) {
            const other = groups[otherIndex];
            const half = (group.size + other.size) / 2;
            if (Math.abs(group.x - other.x) < half && Math.abs(group.y - other.y) < half) {
              const a = find(index);
              const b = find(otherIndex);
              if (a !== b) {
                const first = extents[a];
                const second = extents[b];
                const union = {
                  left: Math.min(first.left, second.left),
                  right: Math.max(first.right, second.right),
                  top: Math.min(first.top, second.top),
                  bottom: Math.max(first.bottom, second.bottom),
                };
                if (union.right - union.left > MAX_GROUP_SPAN || union.bottom - union.top > MAX_GROUP_SPAN) continue;
                const root = Math.min(a, b);
                roots[Math.max(a, b)] = root;
                extents[root] = union;
                merged = true;
              }
            }
          }
        }
      }
      const key = `${Math.floor(group.x / CELL_SIZE)},${Math.floor(group.y / CELL_SIZE)}`;
      const cell = cells.get(key) ?? [];
      cell.push(index);
      cells.set(key, cell);
    });
    if (!merged) break;
    const components = new Map<number, PinGroup[]>();
    groups.forEach((group, index) => {
      const root = find(index);
      const component = components.get(root) ?? [];
      component.push(group);
      components.set(root, component);
    });
    groups = Array.from(components, ([root, component]) => {
      if (component.length === 1) return component[0];
      const ids = component.flatMap((group) => group.ids).sort();
      bounds.set(ids[0], extents[root]);
      const selected = component.find((group) => group.ids.includes(selectedId ?? ""));
      if (selected) return { ...selected, ids };
      return {
        ids,
        x: component.reduce((sum, group) => sum + group.x * group.ids.length, 0) / ids.length,
        y: component.reduce((sum, group) => sum + group.y * group.ids.length, 0) / ids.length,
        size: GROUP_SIZE,
      };
    });
  }
  return groups;
}

// 화면에 걸친 장소가 하나라도 있으면 묶음을 남긴다. 누름 영역의
// 화면 맞춤은 그룹이 확정된 뒤 적용해 이동 중 멤버십에 영향을 주지 않는다.
export function visiblePinGroups(
  pins: readonly ScreenPin[],
  selectedId: string | null | undefined,
  viewport: { width: number; height: number },
): PinGroup[] {
  const visible = new Set(pins.filter(({ id, x, y }) =>
    id === selectedId || (x >= 0 && x <= viewport.width && y >= 0 && y <= viewport.height),
  ).map(({ id }) => id));
  return clusterPins(pins, selectedId).flatMap((group) => {
    if (!group.ids.some((id) => visible.has(id))) return [];
    if (group.ids.length === 1 || group.ids.includes(selectedId ?? "")) return [group];
    return [{
      ...group,
      x: fitClusterAxis(group.x, viewport.width),
      y: fitClusterAxis(group.y, viewport.height),
    }];
  });
}

// 같은 배율에서 카메라를 옮겨도 장소가 속한 지도 격자는 바뀌지 않는다.
export function fixedPlaceGroups(
  pins: readonly ScreenPin[],
  selectedId: string | null | undefined,
  viewport: { width: number; height: number },
  origin: Pick<ScreenPin, "x" | "y">,
): PinGroup[] {
  const cells = new Map<string, { column: number; row: number; pins: ScreenPin[] }>();
  const groups: PinGroup[] = [];
  const visible = ({ x, y }: Pick<ScreenPin, "x" | "y">) =>
    x >= 0 && x <= viewport.width && y >= 0 && y <= viewport.height;
  for (const pin of pins) {
    if (pin.id === selectedId) {
      groups.push({ ...pin, ids: [pin.id] });
      continue;
    }
    const column = Math.floor((pin.x - origin.x) / CELL_SIZE);
    const row = Math.floor((pin.y - origin.y) / CELL_SIZE);
    const key = `${column},${row}`;
    const cell = cells.get(key);
    if (cell) cell.pins.push(pin);
    else cells.set(key, { column, row, pins: [pin] });
  }
  for (const cell of cells.values()) {
    if (cell.pins.length === 1) {
      const [pin] = cell.pins;
      if (visible(pin)) groups.push({ ...pin, ids: [pin.id] });
      continue;
    }
    const x = origin.x + (cell.column + 0.5) * CELL_SIZE;
    const y = origin.y + (cell.row + 0.5) * CELL_SIZE;
    if (visible({ x, y })) groups.push({ x, y, size: GROUP_SIZE, ids: cell.pins.map(({ id }) => id).sort() });
  }
  return groups;
}

export function clusterKey(ids: readonly string[]): string {
  return JSON.stringify(ids);
}

export function clusterCenter<T extends { latitude: number; longitude: number }>(places: readonly T[]) {
  const latitude = places.map((place) => place.latitude);
  const longitude = places.map((place) => place.longitude);
  const minLatitude = Math.min(...latitude);
  const maxLatitude = Math.max(...latitude);
  const minLongitude = Math.min(...longitude);
  const maxLongitude = Math.max(...longitude);
  return {
    point: {
      latitude: (minLatitude + maxLatitude) / 2,
      longitude: (minLongitude + maxLongitude) / 2,
    },
    latitudeSpan: maxLatitude - minLatitude,
    longitudeSpan: maxLongitude - minLongitude,
  };
}

export function clusterLabel(count: number): string {
  return '장소 ' + count + '곳, 확대하거나 묶음 목록 보기';
}
