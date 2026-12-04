/** 화면 배치만 계산한다. 선택/권한/저장은 호출하지 않는다. */
export function profileOrbit(count: number, rotation = 0) {
  if (count < 1) return [];
  const slots = Math.min(count, 5);
  const step = count > 5 ? 32.5 : count === 1 ? 0 : Math.min(130, (count - 1) * 45) / (count - 1);
  const centre = (slots - 1) / 2 + Math.max(0, Math.min(count - slots, rotation));
  return Array.from({ length: count }, (_, index) => {
    const offset = index - centre;
    const angle = offset * step;
    return { index, angle, visible: Math.abs(angle) <= 65.001, peek: Math.abs(angle) > 65.001 && Math.abs(angle) <= 97.501 };
  });
}
