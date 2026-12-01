"use client";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { ServerPetStatus } from "./ServerPetStatus";
import { GardenSky } from "./GardenSky";
import { Photo } from "@/components/Photo";
import styles from "./HomeScreen.module.css";

export function ServerHomeScreen() {
  const { state } = useSelectedPetContext();
  if (state.status !== "ready" || !state.pet) return <ServerPetStatus />;
  const pet = state.pet;
  if (pet.mode === "GARDEN") return <GardenSky key={pet.id} pet={{ id: pet.id, name: pet.name, photoUrl: pet.profilePhoto?.thumbnailUrl ?? "" }} />;
  return <>
    <section className={styles.welcomeCard}>
      <div className={styles.welcomeIdentity}>
        <div className={styles.welcomePortrait}><Photo src={pet.profilePhoto?.thumbnailUrl} alt={`${pet.name} 프로필`} /></div>
        <div className={styles.welcomeHeading}>
          <h1 className={styles.welcomeName}>{pet.name}</h1>
          <div className={styles.welcomeFacts}>
            {pet.ageByYear !== null && <span>{pet.ageByYear}살</span>}
            {pet.birthday && <time dateTime={pet.birthday}>{pet.birthday}</time>}
          </div>
        </div>
      </div>
    </section>
    <p className="muted" role="status">기록과 오늘의 질문을 연결하고 있어요.</p>
  </>;
}
