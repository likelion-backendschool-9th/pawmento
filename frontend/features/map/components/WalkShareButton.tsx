"use client";

import { useEffect, useRef, useState } from "react";
import { createWalkShareCard } from "./walkShareCard";
import { useApp } from "@/app/AppProvider";
import type { ShareMap } from "../utils/walkShareMap";
import styles from "./WalkShareButton.module.css";

type Props = Omit<Parameters<typeof createWalkShareCard>[0], "map"> & {
  activityStatus: "ready" | "loading" | "failed";
  retryActivities: () => void;
  // 서버 산책이면 지도 바탕을 받는다. 데모·예시 산책은 null이다(#979-R5)
  mapWalkId?: string | null;
};

export function WalkShareButton({ activityStatus, retryActivities, mapWalkId = null, ...props }: Props) {
  const pending = useRef(false);
  // 공유 창은 누른 직후에 열어야 해서(iOS는 기다리면 막는다) 지도는 버튼이 보일 때 미리 받아 둔다
  const { dependencies } = useApp();
  const map = useRef<Promise<ShareMap | null> | null>(null);
  useEffect(() => {
    map.current = mapWalkId ? dependencies.walkHistory.loadShareMap(mapWalkId).catch(() => null) : Promise.resolve(null);
  }, [dependencies, mapWalkId]);
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState("");

  async function share() {
    if (pending.current || activityStatus !== "ready") return;
    pending.current = true;
    setBusy(true);
    setStatus("");
    try {
      const file = await createWalkShareCard({ ...props, map: await (map.current ?? Promise.resolve(null)) });
      if (navigator.share && navigator.canShare?.({ files: [file] })) {
        await navigator.share({ files: [file], title: "PawMento 산책 기록" });
      } else {
        const url = URL.createObjectURL(file);
        const link = document.createElement("a");
        link.href = url;
        link.download = file.name;
        document.body.append(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        setStatus("산책 카드 이미지를 다운로드했어요.");
      }
    } catch (error) {
      if (!(error instanceof DOMException && error.name === "AbortError")) {
        setStatus("산책 카드를 공유하지 못했어요. 다시 시도해 주세요.");
      }
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  if (activityStatus === "failed") {
    return (
      <div className={styles.share}>
        <p role="status">사진을 불러오지 못했어요.</p>
        <button type="button" onClick={retryActivities}>사진 다시 불러오기</button>
      </div>
    );
  }

  return (
    <div className={styles.share}>
      <button type="button" disabled={busy || activityStatus !== "ready"} onClick={() => void share()}>
        {busy ? "산책 카드 만드는 중…" : activityStatus === "loading" ? "사진 확인 중…" : "산책 카드 공유"}
      </button>
      {status && <p role="status">{status}</p>}
    </div>
  );
}
