"use client";
import { useEffect, useId, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import s from "./FeedScreen.module.css";

export type FeedAppearance = {
  nickname: string;
  bio: string;
  avatar: string;
  cover: string;
};
export function FeedProfileEditor({
  value,
  tag,
  demo,
  onSave,
  onClose,
}: {
  value: FeedAppearance;
  tag?: string;
  demo: boolean;
  onSave: (next: FeedAppearance) => Promise<void>;
  onClose: () => void;
}) {
  const [draft, setDraft] = useState(value);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const ref = useRef<HTMLDialogElement>(null);
  const uid = useId();
  useEffect(() => {
    ref.current!.showModal();
  }, []);
  async function selectPhoto(
    file: File | undefined,
    field: "avatar" | "cover",
  ) {
    if (!file) return;
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      setError("JPG, PNG, WebP 사진을 골라 주세요.");
      return;
    }
    if (file.size > 15 * 1024 * 1024) {
      setError("15MB 이하의 사진을 골라 주세요.");
      return;
    }
    try {
      const image = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = reject;
        reader.readAsDataURL(file);
      });
      setDraft((current) => ({ ...current, [field]: image }));
      setError("");
    } catch {
      setError("사진을 읽지 못했어요. 다시 선택해 주세요.");
    }
  }
  return (
    <dialog
      ref={ref}
      className={`${s.dialog} ${s.editor}`}
      aria-labelledby={`${uid}-title`}
      onCancel={(event) => {
        if (busy) event.preventDefault();
      }}
      onClose={onClose}
    >
      <form
        onSubmit={async (event) => {
          event.preventDefault();
          if (!draft.nickname.trim()) {
            setError("닉네임을 입력해 주세요.");
            return;
          }
          setBusy(true);
          setError("");
          try {
            await onSave({
              ...draft,
              nickname: draft.nickname.trim(),
              bio: draft.bio.trim(),
            });
            onClose();
          } catch (cause) {
            setError(
              cause instanceof Error ? cause.message : "저장하지 못했어요.",
            );
          } finally {
            setBusy(false);
          }
        }}
      >
        <header>
          <div>
            <h2 id={`${uid}-title`}>프로필 수정</h2>
          </div>
          <button
            type="button"
            disabled={busy}
            onClick={onClose}
            aria-label="닫기"
          >
            <Icon name="close" />
          </button>
        </header>
        <fieldset disabled={busy} className={s.editorFields}>
          <label className={s.coverPicker} aria-disabled={!demo}>
            {draft.cover ? (
              <Photo
                src={draft.cover}
                alt="선택한 헤더"
                className={s.coverPhoto}
              />
            ) : (
              <span className={s.coverArt} />
            )}
            <span className={s.photoLabel}>
              <Icon name="camera" size={16} />
              헤더 사진 바꾸기
            </span>
            <input
              type="file"
              accept="image/jpeg,image/png,image/webp"
              aria-label="헤더 사진"
              disabled={!demo}
              onChange={(event) => {
                void selectPhoto(event.target.files?.[0], "cover");
                event.target.value = "";
              }}
            />
          </label>
          <div className={s.editorIdentity}>
            <label className={s.avatarPicker} aria-disabled={!demo}>
              <span className={s.avatarPreview}>
                {draft.avatar ? (
                  <Photo
                    src={draft.avatar}
                    alt="선택한 프로필"
                    className={s.editAvatarPhoto}
                  />
                ) : (
                  <span>
                    {Array.from(draft.nickname)[0] || <Icon name="user" />}
                  </span>
                )}
                <span className={s.cameraBadge}>
                  <Icon name="camera" size={18} />
                </span>
              </span>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                aria-label="프로필 사진"
                disabled={!demo}
                onChange={(event) => {
                  void selectPhoto(event.target.files?.[0], "avatar");
                  event.target.value = "";
                }}
              />
            </label>
            <div className={s.editorNameLine}>
              <input
                className={s.editorName}
                aria-label="닉네임"
                value={draft.nickname}
                required
                maxLength={20}
                style={{
                  width: `${
                    Math.max(
                      4,
                      Array.from(draft.nickname).reduce(
                        (width, character) =>
                          width + (character.charCodeAt(0) > 127 ? 2 : 1),
                        0,
                      ),
                    ) + 1
                  }ch`,
                }}
                onChange={(event) =>
                  setDraft((current) => ({
                    ...current,
                    nickname: event.target.value,
                  }))
                }
              />
              {tag && <span className={s.editorTag}>#{tag}</span>}
            </div>
          </div>
          {!demo && (
            <p className={s.editorNote}>
              사진·헤더·내 소개는 연결 준비 중이에요. 지금은 닉네임을 수정할 수
              있어요.
            </p>
          )}
          <label className={s.field}>
            내 소개
            <span className={s.bioBox}>
              <textarea
                aria-label="내 소개"
                value={draft.bio}
                disabled={!demo}
                maxLength={160}
                rows={3}
                placeholder="나와 우리 아이의 이야기를 짧게 소개해 주세요."
                onChange={(event) =>
                  setDraft((current) => ({
                    ...current,
                    bio: event.target.value,
                  }))
                }
              />
              <small aria-hidden="true">{draft.bio.length} / 160</small>
            </span>
          </label>
        </fieldset>
        <div className={s.editorFooter}>
          {demo && (
            <p className={s.editorNote}>
              실제 계정에 저장되지 않는 디자인 미리보기예요.
            </p>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button type="submit" className={s.saveProfile} disabled={busy}>
            {busy ? "저장 중…" : "프로필 저장"}
          </button>
        </div>
      </form>
    </dialog>
  );
}
