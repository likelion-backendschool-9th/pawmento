import type { ManagedPet } from "../types/ManagedPet";
import { managedPetBirthInfo } from "../utils/managedPetBirthInfo";
import styles from "./ManagedPetBirthInfo.module.css";

export function ManagedPetBirthInfo({ pet, compactDate }: { pet: ManagedPet; compactDate?: boolean }) {
  const { value, label, age } = managedPetBirthInfo(pet, compactDate);

  return (
    <div className={styles.birthInfo}>
      <strong>{value}</strong>
      <span>
        {label}
        {age && <> <wbr /><span className={styles.age}>· {age}</span></>}
      </span>
    </div>
  );
}
