import type { ReactNode } from "react";
import { Icon } from "./Icon";
import s from "./VoiceAttachmentPreview.module.css";

export function VoiceAttachmentPreview({ children, action, disabled, onRemove, removeLabel = "첨부 목소리 삭제" }: {
  children: ReactNode;
  action?: ReactNode;
  disabled: boolean;
  onRemove: () => void;
  removeLabel?: string;
}) {
  return (
    <div className={s.preview}>
      <div className={s.player}>{children}</div>
      <button className={s.remove} type="button" aria-label={removeLabel} disabled={disabled} onClick={onRemove}>
        <Icon name="close" size={15} />
      </button>
      {action && <div className={s.action}>{action}</div>}
    </div>
  );
}
