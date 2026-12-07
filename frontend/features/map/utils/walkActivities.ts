import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import type { MapPoint } from "../types/MapBounds";

export type WalkActivityKind = "stool" | "urine" | "photo";
export type WalkActivity = { id?: string; kind: WalkActivityKind; point: MapPoint; recordedAt?: string; photo?: string };
export const activityLabels = { stool: "배변", urine: "소변", photo: "사진" };
export const activityColors = {
  stool: { surface: "#fce9d1", ink: "#804a0b" },
  urine: { surface: "#d8e8fc", ink: "#074fe1" },
  photo: { surface: "#e8efcf", ink: "#31531f" },
};

function readActivities(key: string): WalkActivity[] {
  try {
    const value = JSON.parse(localStorage.getItem(key) ?? "[]");
    return Array.isArray(value) ? value.filter((item) =>
      item && Object.hasOwn(activityLabels, item.kind) &&
      Number.isFinite(item.point?.latitude) && Number.isFinite(item.point?.longitude) &&
      (item.photo === undefined || (typeof item.photo === "string" && /^data:image\/(jpeg|png|webp);base64,/.test(item.photo)))
    ) : [];
  } catch {
    return [];
  }
}

export function useWalkActivities(walkId: string | null) {
  const { account, dependencies } = useApp();
  const key = walkId ? `pawmento.walk.activities.${walkId}` : null;
  const server = !!account && !isDemoAccount(account) && !!walkId && /^[1-9]\d*$/.test(walkId);
  const [snapshot, setSnapshot] = useState<{ key: string; items: WalkActivity[] } | null>(null);
  const [remote, setRemote] = useState<{ key: string; items: WalkActivity[] } | null>(null);
  const local = key ? snapshot?.key === key ? snapshot.items : readActivities(key) : [];
  const shared = server && remote?.key === key ? remote.items : [];
  const serverIds = new Set(shared.map(({ id }) => id));
  const items = shared.map<WalkActivity>((activity) => ({
    ...activity, photo: local.find(({ id }) => id === activity.id)?.photo,
  })).concat(local.filter(({ id }) => !id || !serverIds.has(id)));

  useEffect(() => {
    if (!server || !key || !walkId) return;
    let current = true;
    void dependencies.walkActivities.list(walkId).then((items) => {
      if (!current) return;
      setRemote((previous) => {
        const fetchedIds = new Set(items.map(({ id }) => id));
        const justSaved = previous?.key === key ? previous.items.filter(({ id }) => !fetchedIds.has(id)) : [];
        return { key, items: [...items, ...justSaved] };
      });
    }).catch(() => {});
    return () => { current = false; };
  }, [dependencies, key, server, walkId]);

  async function add(activity: WalkActivity): Promise<"server" | "local" | "failed"> {
    if (!key || !walkId) return "failed";
    const entry = { ...activity, id: globalThis.crypto.randomUUID(), recordedAt: activity.recordedAt ?? new Date().toISOString() };
    let savedLocally = false;
    try {
      const next = [...readActivities(key), entry];
      localStorage.setItem(key, JSON.stringify(next));
      setSnapshot({ key, items: next });
      savedLocally = true;
    } catch {
      // A server account can still save activity metadata when browser storage is full.
    }
    if (server) {
      try {
        await dependencies.walkActivities.add(walkId, entry);
        setRemote((previous) => {
          const known = previous?.key === key ? previous.items : [];
          return { key, items: [...known.filter(({ id }) => id !== entry.id), entry] };
        });
        return entry.photo && !savedLocally ? "failed" : "server";
      } catch {
        // The local record remains visible if the network request fails.
      }
    }
    return savedLocally ? "local" : "failed";
  }

  return { items, add };
}

export const activityIconPaths = {
  stool: "M6 20h12a4 4 0 0 0 1-7.9 3.6 3.6 0 0 0-3.7-3.7c.3-1.9-.8-3.5-2.4-4.3.2 1.8-1.3 2.5-2.7 3.1A4 4 0 0 0 7.5 11 4.5 4.5 0 0 0 6 20Z",
  urine: "M12 3c3.2 4.5 6.5 8.3 6.5 12a6.5 6.5 0 1 1-13 0c0-3.7 3.3-7.5 6.5-12Z",
  photo: "M3 8h4l2-3h6l2 3h4a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1Z M15.5 13.5a3.5 3.5 0 1 0-7 0 3.5 3.5 0 1 0 7 0Z",
};

// Separate icons that share a GPS fix without changing the saved coordinates.
export function activityPinOffsets(activities: readonly WalkActivity[]) {
  const positions = new Map<string, number[]>();
  activities.forEach(({ point }, index) => {
    const key = `${point.latitude},${point.longitude}`;
    const group = positions.get(key) ?? [];
    group.push(index);
    positions.set(key, group);
  });
  const offsets = activities.map(() => 0);
  for (const group of positions.values()) {
    group.forEach((index, order) => { offsets[index] = order - (group.length - 1) / 2; });
  }
  return offsets;
}
