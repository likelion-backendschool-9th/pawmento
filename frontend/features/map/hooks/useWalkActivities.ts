"use client";

import { useEffect, useState } from "react";
import { useApp } from "@/app/AppProvider";
import { isDemoAccount } from "@/features/member/types/account";
import { activityLabels, type WalkActivity } from "../utils/walkActivities";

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
  const [failedKey, setFailedKey] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const local = !server && key ? snapshot?.key === key ? snapshot.items : readActivities(key) : [];
  const items = server ? remote?.key === key ? remote.items : [] : local;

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
    }).catch(() => { if (current) setFailedKey(key); });
    return () => { current = false; };
  }, [attempt, dependencies, key, server, walkId]);

  async function add(activity: WalkActivity): Promise<"server" | "local" | "failed" | "consent"> {
    if (!account || !key || !walkId) return "failed";
    const entry = { ...activity, id: globalThis.crypto.randomUUID(), recordedAt: activity.recordedAt ?? new Date().toISOString() };
    if (server) {
      try {
        await dependencies.walkActivities.add(walkId, entry);
        setRemote((previous) => {
          const known = previous?.key === key ? previous.items : [];
          return { key, items: [...known.filter(({ id }) => id !== entry.id), entry] };
        });
        return "server";
      } catch (error) {
        return error instanceof Error && "code" in error && error.code === "LOCATION_CONSENT_REQUIRED" ? "consent" : "failed";
      }
    }
    try {
      const next = [...readActivities(key), entry];
      localStorage.setItem(key, JSON.stringify(next));
      setSnapshot({ key, items: next });
      return "local";
    } catch {
      return "failed";
    }
  }

  const status = !server || remote?.key === key ? "ready" : failedKey === key ? "failed" : "loading";
  function retry() {
    if (status !== "failed") return;
    setFailedKey(null);
    setAttempt((previous) => previous + 1);
  }

  return { items, add, status, retry } as const;
}
