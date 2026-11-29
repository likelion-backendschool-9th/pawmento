import { useRef } from "react";

import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";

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
    <div className="photo-picker">
      {preview || useDefaultPhoto ? <Photo src={preview} alt={alt} /> : (
        <div className="upload-placeholder">
          <Icon name="camera" size={34} />
          <strong>이 순간을 함께 담아볼까요?</strong>
          <span>JPG · PNG · WebP / 최대 15MiB</span>
        </div>
      )}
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
      <button type="button" className="button secondary" disabled={disabled} onClick={() => input.current?.click()}>
        <Icon name="plus" size={16} />
        사진 선택하기
      </button>
      {onClear && (
        <button type="button" className="text-link" disabled={disabled} onClick={onClear}>
          {clearLabel ?? "사진 선택 취소"}
        </button>
      )}
    </div>
  );
}
