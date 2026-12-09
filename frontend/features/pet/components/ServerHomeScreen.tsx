"use client";
import { useSelectedPetContext } from "../hooks/SelectedServerPet";
import { ServerPetStatus } from "./ServerPetStatus";
import { GardenSky } from "./GardenSky";
import { ServerDailyHome } from "./ServerDailyHome";
import { useApp } from "@/app/AppProvider";
import { Photo } from "@/components/Photo";
import styles from "./HomeScreen.module.css";

export function ServerHomeScreen() {
  const { state, saveState, retrySave } = useSelectedPetContext();
  const { account } = useApp();
  if (state.status !== "ready" || !state.pet) return <ServerPetStatus />;
  const pet = state.pet;
  // 선택 저장에 실패해도 확인된 홈은 그대로 두고, 다른 기기에서 이어지지 않는다는 것만 알린다(#626-S5)
  const saveNotice = saveState.status === "failed" && saveState.petId === pet.id && (
    <p className="error" role="alert">
      다음에 이어볼 아이를 저장하지 못했어요.{" "}
      <button type="button" className="text-link" onClick={retrySave}>다시 시도</button>
    </p>
  );
  if (pet.mode === "GARDEN") return <>{saveNotice}<GardenSky key={pet.id} pet={{ id: pet.id, name: pet.name, photoUrl: pet.profilePhoto?.thumbnailUrl ?? "" }} /></>;
  return <div className={styles.dailyHome}>
    {saveNotice}
    <section className={styles.welcomeCard}>
      <div className={styles.welcomeIdentity}>
        <div className={styles.welcomePortrait}><Photo src={pet.profilePhoto?.thumbnailUrl} alt={`${pet.name} 프로필`} /></div>
        <div className={styles.welcomeHeading}>
          <h1 className={styles.welcomeName}>{pet.name}</h1>
          {(pet.ageByYear !== null || pet.birthday) && <div className={styles.welcomeFacts}>
            {pet.ageByYear !== null && <span>{pet.ageByYear}살</span>}
            {pet.ageByYear !== null && pet.birthday && <span aria-hidden="true">·</span>}
            {pet.birthday && <time dateTime={pet.birthday}>{pet.birthday.replaceAll("-", ".")}</time>}
          </div>}
        </div>
      </div>
    </section>
    {account && <ServerDailyHome pet={pet} accountId={account.id} />}
  </div>;
}
