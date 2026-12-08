"use client";
import { useState } from "react";
import { useApp } from "@/app/AppProvider";
import { useMyLocation } from "../hooks/useMyLocation";
import { MEMORY_LOCATION_INTRO_KEY, memoryMapFix } from "../utils/memoryMapLocation";
import { MEMORY_LOCATION_DENIED_REASON, MEMORY_LOCATION_INTRO } from "../utils/myLocationText";
import { LocationNotice } from "./LocationNotice";
import { MyLocationButton } from "./MyLocationButton";
import styles from "./MapScreen.module.css";

// 추억 지도 오른쪽 아래의 "내 위치"(#967-R3). 흐름은 정보 지도의 내 위치(#226)와 같고, 위치를 읽은 순간
// 위치정보 이용 확인자료용 요청을 따로 보낸다(#967-S13). 위치는 이 화면의 메모리에만 둔다
export function useMemoryMapLocation() {
  const { dependencies } = useApp();
  const [me, setMe] = useState<{ point: { latitude: number; longitude: number }; accuracy: number; token: number } | null>(null);
  const my = useMyLocation(
    (fix) => memoryMapFix(dependencies.places, fix, (value) => setMe((previous) => ({ ...value, token: (previous?.token ?? 0) + 1 }))),
    MEMORY_LOCATION_INTRO_KEY,
  );
  const button = (
    <div className={styles.locateDock}>
      <MyLocationButton
        reading={my.state.status === "reading"}
        located={me !== null}
        supported={my.supported}
        onPress={() => void my.press()}
      />
    </div>
  );
  const notice = (
    <LocationNotice
      status={my.state.status}
      intro={MEMORY_LOCATION_INTRO}
      deniedReason={MEMORY_LOCATION_DENIED_REASON}
      onContinue={() => void my.continueIntro()}
      onDismiss={my.dismiss}
      onRetry={() => void my.press()}
    />
  );
  return { me, button, notice };
}
