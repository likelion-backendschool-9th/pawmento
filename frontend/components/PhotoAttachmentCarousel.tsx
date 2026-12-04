"use client";
import Image from "next/image";
import { useCallback, useLayoutEffect, useRef, useState } from "react";
import { Icon } from "./Icon";
import { Photo } from "./Photo";
import { clampSlide } from "../lib/mediaAttachments";
import s from "./PhotoAttachmentCarousel.module.css";

export type PhotoSlide = {
  id: string;
  src: string;
  label: string;
  remove: () => void;
  moveForward?: () => void;
  moveBackward?: () => void;
  status?: string;
  retry?: () => void;
};

type CarouselProps =
  | { photos: PhotoSlide[]; disabled: boolean; readOnly?: false }
  | { photos: Pick<PhotoSlide, "id" | "src">[]; readOnly: true };

export function AttachmentPhoto({ src, alt, className }: { src: string; alt: string; className: string }) {
  const [failedSource, setFailedSource] = useState<string>();
  return (
    <span className={`photo ${className}`}>
      {/* 인증 파일은 응답 경로를 브라우저의 이미지 요청에 그대로 쓴다. */}
      {failedSource !== src && (
        <Image key={src} src={src} overrideSrc={src} alt={alt} fill unoptimized onError={() => setFailedSource(src)} />
      )}
    </span>
  );
}

export function PhotoAttachmentCarousel(props: CarouselProps) {
  const { photos } = props;
  const track = useRef<HTMLDivElement>(null);
  const movedPhoto = useRef<string | null>(null);
  const [position, setPosition] = useState(0);
  const current = clampSlide(position, photos.length);
  const go = useCallback((index: number, behavior?: ScrollBehavior) => {
    const node = track.current;
    const slide = node?.children[index];
    if (node && slide instanceof HTMLElement) node.scrollTo({ left: slide.offsetLeft, behavior });
  }, []);
  useLayoutEffect(() => {
    if (movedPhoto.current === null) return;
    const index = photos.findIndex((photo) => photo.id === movedPhoto.current);
    movedPhoto.current = null;
    if (index >= 0) go(index, "instant");
  }, [go, photos]);
  function move(id: string, action: () => void) {
    movedPhoto.current = id;
    action();
  }
  return (
    <section className={s.carousel} aria-label="첨부한 사진" aria-roledescription="캐러셀">
      <div className={s.heading}>
        <strong>사진 <span>{photos.length}장</span></strong>
        <div className={s.controls}>
          <span className={s.count} aria-live="polite">{current + 1} / {photos.length}</span>
          {photos.length > 1 && <>
            <button type="button" aria-label="이전 사진" disabled={current === 0} onClick={() => go(current - 1)}><Icon name="chevron" size={17} /></button>
            <button type="button" aria-label="다음 사진" disabled={current === photos.length - 1} onClick={() => go(current + 1)}><Icon name="chevron" size={17} /></button>
          </>}
        </div>
      </div>
      <div ref={track} className={s.track} tabIndex={0} role="group" aria-label="사진 목록 · 좌우로 넘겨보세요"
        onKeyDown={event => {
          if (event.target !== event.currentTarget) return;
          if (event.key === "ArrowRight" || event.key === "ArrowLeft") {
            event.preventDefault();
            go(clampSlide(current + (event.key === "ArrowRight" ? 1 : -1), photos.length));
          }
        }}
        onScroll={event => {
          const node = event.currentTarget;
          const slides = Array.from(node.children) as HTMLElement[];
          const nearest = slides.reduce((best, slide, index) => Math.abs(slide.offsetLeft - node.scrollLeft) < Math.abs(slides[best].offsetLeft - node.scrollLeft) ? index : best, 0);
          setPosition(nearest);
        }}>
        {props.readOnly ? props.photos.map((photo, index) => (
          <div key={photo.id} className={s.slide} role="group" aria-roledescription="슬라이드" aria-label={`${index + 1} / ${photos.length}`}>
            <AttachmentPhoto src={photo.src} alt={`${index + 1}번째 사진`} className={s.photo} />
          </div>
        )) : props.photos.map((photo, index) => {
          const { disabled } = props;
          const { moveForward, moveBackward, status, retry } = photo;
          const hasActions = moveForward || moveBackward || retry;
          const hasDetails = hasActions || status;
          const preview = <>
            <Photo src={photo.src} alt={`${index + 1}번째 사진`} className={s.photo} />
            <button type="button" className={s.remove} aria-label={`${index + 1}번째 사진 삭제`} disabled={disabled} onClick={photo.remove}><Icon name="close" size={17} /></button>
            <span className={s.caption} title={photo.label}>{photo.label}</span>
          </>;
          return (
            <div key={photo.id} className={hasDetails ? `${s.slide} ${s.withDetails}` : s.slide} role="group" aria-roledescription="슬라이드" aria-label={`${index + 1} / ${photos.length}`}>
              {hasDetails ? <div className={s.frame}>{preview}</div> : preview}
              {hasDetails && <div className={s.details}>
                {status && <p role="status">{status}</p>}
                {hasActions && <div className={s.actions}>
                  {moveForward && <button type="button" aria-label={`${index + 1}번째 사진 앞으로`} disabled={disabled || index === 0} onClick={() => move(photo.id, moveForward)}>앞으로</button>}
                  {moveBackward && <button type="button" aria-label={`${index + 1}번째 사진 뒤로`} disabled={disabled || index === photos.length - 1} onClick={() => move(photo.id, moveBackward)}>뒤로</button>}
                  {retry && <button type="button" disabled={disabled} onClick={retry}>다시 올리기</button>}
                </div>}
              </div>}
            </div>
          );
        })}
      </div>
      {photos.length > 1 && <div className={s.pagination} aria-label="사진 선택">
        {photos.map((photo, index) => <button key={photo.id} type="button" aria-label={`${index + 1}번째 사진 보기`} aria-current={index === current ? "true" : undefined} onClick={() => go(index)}><span /></button>)}
      </div>}
    </section>
  );
}
