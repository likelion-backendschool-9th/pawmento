import { useRef } from "react";

import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import styles from "@/components/PhotoPicker.module.css";

export function PetProfilePhotoPicker({
  preview, alt, disabled, onSelect, onClear, clearLabel, useDefaultPhoto,
}: {
  preview?: string;
  alt: string;
  disabled: boolean;
  onSelect: (file: File) => void;
  onClear?: () => void;
  clearLabel?: string;
  useDefaultPhoto?: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  return (
    <div className={`photo-picker ${styles.picker}`}>
      <button
        type="button"
        className={styles.surface}
        disabled={disabled}
        aria-label={preview ? "사진 바꾸기" : "사진 추가"}
        onClick={() => input.current?.click()}
      >
        {preview || useDefaultPhoto ? <>
          <Photo src={preview} alt={alt} />
          <span className={styles.caption}><Icon name="camera" size={17} />{preview ? "사진 바꾸기" : "사진 추가"}</span>
        </> : <span className={styles.placeholder}>
          <Icon name="camera" size={28} />
          <strong>사진 추가</strong>
        </span>}
      </button>
      <input
        ref={input}
        className="visually-hidden"
        aria-label="프로필 사진 파일"
        tabIndex={-1}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        disabled={disabled}
        onChange={(event) => {
          const file = event.currentTarget.files?.[0];
          event.currentTarget.value = "";
          if (file) onSelect(file);
        }}
      />
      {onClear && (
        <button type="button" className="text-link" disabled={disabled} onClick={onClear}>
          {clearLabel ?? "사진 선택 취소"}
        </button>
      )}
    </div>
  );
}
