import type { WalkPoint } from "../types/Walk.ts";
import { formatDistance, formatDuration, pathDistance } from "./walk.ts";

type ActiveWalk = {
  pet: { id: string; name: string };
  phase: string;
  closed: boolean;
  outingVisible?: boolean;
  points: readonly WalkPoint[];
  seconds: number;
};

export function walkReturnBar(pathname: string, active: ActiveWalk | null) {
  if (!active || (active.phase !== "walking" && active.phase !== "ending")) return null;

  const href = `/pets/${encodeURIComponent(active.pet.id)}/map/walk`;
  if (active.outingVisible ?? (pathname === href)) return null;

  if (active.closed) return { href, name: active.pet.name, status: "closed" as const };

  const distance = formatDistance(pathDistance(active.points));
  const duration = formatDuration(active.seconds);
  return {
    href,
    status: "recording" as const,
    name: active.pet.name,
    distance: `${distance.value}${distance.unit}`,
    duration: duration.startsWith("00:") ? duration.slice(3) : duration,
  };
}
