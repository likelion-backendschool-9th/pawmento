import { Icon } from "@/components/Icon";
import type { DiaryLocation } from "../types/DiaryLocation";
import styles from "./ServerDiary.module.css";

export function SavedDiaryLocation({ location }: { location: DiaryLocation | null | undefined }) {
  const address = location?.mode !== "NONE" ? location?.placeName?.trim() : undefined;
  if (!address) return null;
  return <p className={styles.place}>
    <Icon name="pin" size={16} />
    <span><span className="visually-hidden">저장된 장소 </span>{address}</span>
  </p>;
}
