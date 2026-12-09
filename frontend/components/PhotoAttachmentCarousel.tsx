"use client";
import Image from "next/image";
import { useCallback, useEffect, useLayoutEffect, useRef, useState, type PointerEvent, type ReactNode } from "react";
import { Icon } from "./Icon";
import { Photo } from "./Photo";
import { clampSlide } from "../lib/mediaAttachments";
import { nearestPhotoIndex, photoDragStarted, photoPositionText } from "../lib/photoInteractions";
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
  retryLabel?: string;
};

type EditableCarouselProps = {
  photos: PhotoSlide[];
  disabled: boolean;
  readOnly?: false;
  onReorder?: (from: string, to: string) => void;
};
type ReadingCarouselProps = {
  photos: Pick<PhotoSlide, "id" | "src">[];
  readOnly: true;
  renderPhoto?: (src: string, index: number) => ReactNode;
  onPhotoOpen?: (index: number, trigger: HTMLButtonElement) => void;
};
type CarouselProps = EditableCarouselProps | ReadingCarouselProps;

type PhotoDrag = {
  pointerId: number;
  from: string;
  to: string;
  source: HTMLDivElement;
  startX: number;
  startScroll: number;
  x: number;
  y: number;
  active: boolean;
  timer: ReturnType<typeof setTimeout>;
  frame?: number;
};

export function AttachmentPhoto({ src, alt, className, draggable }: {
  src: string; alt: string; className: string; draggable?: boolean;
}) {
  const [failedSource, setFailedSource] = useState<string>();
  return (
    <span className={`photo ${className}`}>
      {/* 인증 파일은 응답 경로를 브라우저의 이미지 요청에 그대로 쓴다. */}
      {failedSource !== src && (
        <Image key={src} src={src} overrideSrc={src} alt={alt} fill unoptimized draggable={draggable} onError={() => setFailedSource(src)} />
      )}
    </span>
  );
}

export function PhotoAttachmentCarousel(props: CarouselProps) {
  return props.readOnly ? <ReadingPhotoCarousel {...props} /> : <EditablePhotoCarousel {...props} />;
}

function EditablePhotoCarousel(props: EditableCarouselProps) {
  const { photos, disabled, onReorder: reorder } = props;
  const track = useRef<HTMLDivElement>(null);
  const drag = useRef<PhotoDrag | null>(null);
  const [dragging, setDragging] = useState<{ from: string; to: string } | null>(null);
  const movedPhoto = useRef<string | null>(null);
  const landing = useRef<{ slide: HTMLDivElement; left: number } | null>(null);
  const [position, setPosition] = useState(0);
  const current = clampSlide(position, photos.length);
  const canReorder = !disabled && !!reorder && photos.length > 1;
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
  useLayoutEffect(() => {
    const change = landing.current;
    if (!change) return;
    landing.current = null;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const offset = change.left - change.slide.getBoundingClientRect().left;
    if (Math.abs(offset) > 1) change.slide.animate(
      [{ transform: `translateX(${offset}px)` }, { transform: "translateX(0)" }],
      { duration: 180, easing: "ease-out" },
    );
  }, [photos]);
  function move(id: string, action: () => void) {
    movedPhoto.current = id;
    action();
  }
  const cancelDrag = useCallback(() => {
    const pending = drag.current;
    if (!pending) return;
    drag.current = null;
    clearTimeout(pending.timer);
    if (pending.frame !== undefined) cancelAnimationFrame(pending.frame);
    pending.source.style.removeProperty("--drag-offset");
    const node = track.current;
    if (node?.hasPointerCapture(pending.pointerId)) node.releasePointerCapture(pending.pointerId);
    setDragging(null);
  }, []);
  function startDrag(event: PointerEvent<HTMLDivElement>) {
    if (!canReorder || drag.current || !event.isPrimary || event.button !== 0 ||
        !(event.target instanceof Element) || event.target.closest("button")) return;
    const node = track.current;
    const source = event.currentTarget;
    const from = source.dataset.photoId;
    if (!node || !from) return;
    const { pointerId, clientX, clientY } = event;
    const pending: PhotoDrag = {
      pointerId, from, to: from, source, startX: clientX, startScroll: node.scrollLeft,
      x: clientX, y: clientY, active: false,
      timer: setTimeout(() => {
        if (drag.current !== pending) return;
        pending.active = true;
        node.setPointerCapture(pointerId);
        setDragging({ from, to: from });
        const updateTarget = () => {
          if (!node.contains(source)) { cancelDrag(); return; }
          const bounds = node.getBoundingClientRect();
          if (pending.y >= bounds.top && pending.y <= bounds.bottom) {
            if (pending.x < bounds.left + 28) node.scrollLeft -= 6;
            if (pending.x > bounds.right - 28) node.scrollLeft += 6;
          }
          // Measure each original slot so the moving thumbnails do not change the drop target.
          const slides = Array.from(node.children) as HTMLElement[];
          const first = slides[0].offsetLeft, last = slides[slides.length - 1].offsetLeft;
          const offset = Math.max(first - source.offsetLeft, Math.min(
            last - source.offsetLeft, pending.x - pending.startX + node.scrollLeft - pending.startScroll,
          ));
          const center = source.offsetLeft + source.offsetWidth / 2 + offset;
          const distance = (slide: HTMLElement) => Math.abs(slide.offsetLeft + slide.offsetWidth / 2 - center);
          const target = slides.reduce((nearest, slide) => distance(slide) < distance(nearest) ? slide : nearest, source);
          const to = target.dataset.photoId;
          source.style.setProperty("--drag-offset", `${offset}px`);
          if (to && pending.to !== to) {
            pending.to = to;
            setDragging({ from: pending.from, to });
          }
          pending.frame = requestAnimationFrame(updateTarget);
        };
        pending.frame = requestAnimationFrame(updateTarget);
      }, 220),
    };
    drag.current = pending;
  }

  useEffect(() => {
    const node = track.current;
    if (!node || !canReorder) return;
    // A swipe can scroll normally until the long press has started a reorder.
    const preventScroll = (event: TouchEvent) => {
      if (drag.current?.active && event.cancelable) event.preventDefault();
    };
    node.addEventListener("touchmove", preventScroll, { passive: false });
    return () => {
      node.removeEventListener("touchmove", preventScroll);
      cancelDrag();
    };
  }, [canReorder, cancelDrag]);

  function movePointer(event: PointerEvent<HTMLDivElement>) {
    const pending = drag.current;
    if (pending?.pointerId !== event.pointerId) return;
    if (!pending.active) {
      if (Math.hypot(event.clientX - pending.x, event.clientY - pending.y) > 8) cancelDrag();
      return;
    }
    pending.x = event.clientX;
    pending.y = event.clientY;
  }

  function finishDrag(event: PointerEvent<HTMLDivElement>) {
    const pending = drag.current;
    if (pending?.pointerId !== event.pointerId) return;
    const bounds = event.currentTarget.getBoundingClientRect();
    const dropped = canReorder && pending.active && pending.from !== pending.to &&
      event.clientY >= bounds.top && event.clientY <= bounds.bottom;
    if (dropped) landing.current = { slide: pending.source, left: pending.source.getBoundingClientRect().left };
    cancelDrag();
    if (dropped) reorder(pending.from, pending.to);
  }
  const origin = dragging ? photos.findIndex(photo => photo.id === dragging.from) : -1;
  const destination = dragging ? photos.findIndex(photo => photo.id === dragging.to) : -1;
  return (
    <section className={reorder ? `${s.carousel} ${s.editable}` : s.carousel} aria-label="첨부한 사진" aria-roledescription="캐러셀">
      {!reorder && <div className={s.heading}>
        <strong>사진 <span>{photos.length}장</span></strong>
        <div className={s.controls}>
          <span className={s.count} aria-live="polite">{current + 1} / {photos.length}</span>
          {photos.length > 1 && <>
            <button type="button" aria-label="이전 사진" disabled={current === 0} onClick={() => go(current - 1)}><Icon name="chevron" size={17} /></button>
            <button type="button" aria-label="다음 사진" disabled={current === photos.length - 1} onClick={() => go(current + 1)}><Icon name="chevron" size={17} /></button>
          </>}
        </div>
      </div>}
      <div ref={track} className={s.track} tabIndex={0} role="group"
        aria-label={reorder ? "사진 목록 · 길게 눌러 이동하거나 Alt와 방향키로 순서 변경" : "사진 목록 · 좌우로 넘겨보세요"}
        data-reordering={dragging ? "true" : undefined}
        onPointerMove={movePointer}
        onPointerUp={finishDrag}
        onPointerCancel={cancelDrag}
        onPointerLeave={() => { if (!drag.current?.active) cancelDrag(); }}
        onContextMenu={event => { if (canReorder && !(event.target instanceof Element && event.target.closest("button"))) event.preventDefault(); }}
        onDragStart={event => { if (reorder) event.preventDefault(); }}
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
        {photos.map((photo, index) => {
          const { moveForward, moveBackward, status, retry } = photo;
          const hasActions = moveForward || moveBackward || retry;
          const hasDetails = hasActions || status;
          const preview = <>
            {photo.src || !reorder ? <Photo src={photo.src} alt={`${index + 1}번째 사진`} className={s.photo} /> : <span className={s.pendingPhoto}><Icon name="image" size={22} /></span>}
            <button type="button" className={s.remove} aria-label={`${index + 1}번째 사진 삭제`} disabled={disabled} onClick={photo.remove}><Icon name="close" size={17} /></button>
            {!reorder && <span className={s.caption} title={photo.label}>{photo.label}</span>}
          </>;
          return (
            <div key={photo.id} className={hasDetails && !reorder ? `${s.slide} ${s.withDetails}` : s.slide}
              role="group" aria-roledescription="슬라이드" aria-label={`${index + 1} / ${photos.length}`}
              data-photo-id={reorder ? photo.id : undefined}
              data-drag-source={dragging?.from === photo.id ? "true" : undefined}
              data-drop-target={dragging?.to === photo.id && dragging.from !== photo.id ? "true" : undefined}
              data-shift={origin >= 0 && destination >= 0
                ? origin < index && index <= destination ? "backward" : destination <= index && index < origin ? "forward" : undefined
                : undefined}
              tabIndex={canReorder ? 0 : undefined}
              onPointerDown={canReorder ? startDrag : undefined}
              onKeyDown={event => {
                if (!canReorder || event.target !== event.currentTarget || !event.altKey || !["ArrowLeft", "ArrowRight"].includes(event.key)) return;
                const other = photos[index + (event.key === "ArrowRight" ? 1 : -1)];
                if (!other) return;
                event.preventDefault();
                move(photo.id, () => reorder(photo.id, other.id));
              }}>
              {hasDetails ? <div className={s.frame}>{preview}</div> : preview}
              {hasDetails && <div className={s.details}>
                {status && <p role="status">{status}</p>}
                {hasActions && <div className={s.actions}>
                  {moveForward && <button type="button" aria-label={`${index + 1}번째 사진 앞으로`} disabled={disabled || index === 0} onClick={() => move(photo.id, moveForward)}>앞으로</button>}
                  {moveBackward && <button type="button" aria-label={`${index + 1}번째 사진 뒤로`} disabled={disabled || index === photos.length - 1} onClick={() => move(photo.id, moveBackward)}>뒤로</button>}
                  {retry && <button type="button" disabled={disabled} onClick={retry}>{photo.retryLabel ?? "다시 올리기"}</button>}
                </div>}
              </div>}
            </div>
          );
        })}
      </div>
      {reorder ? <div className={s.photoDots} role="img" aria-label={`첨부 사진 ${photos.length}장`}>
        {photos.map(photo => <span key={photo.id} />)}
      </div> : photos.length > 1 && <div className={s.pagination} aria-label="사진 선택">
        {photos.map((photo, index) => <button key={photo.id} type="button" aria-label={`${index + 1}번째 사진 보기`} aria-current={index === current ? "true" : undefined} onClick={() => go(index)}><span /></button>)}
      </div>}
    </section>
  );
}

function nearestReadingSlide(track: HTMLDivElement) {
  const offsets = Array.from(track.children, (slide) => slide instanceof HTMLElement ? slide.offsetLeft : 0);
  return nearestPhotoIndex(offsets, track.scrollLeft);
}

function ReadingPhotoCarousel({ photos, onPhotoOpen, renderPhoto }: ReadingCarouselProps) {
  const gesture = useRef<{ pointerId: number; x: number; scrollLeft: number; dragging: boolean } | null>(null);
  const suppressClick = useRef(false);
  const [position, setPosition] = useState(0);
  const current = clampSlide(position, photos.length);

  function go(track: HTMLDivElement, index: number) {
    const slide = track.children[index];
    if (!(slide instanceof HTMLElement)) return;
    track.scrollTo({ left: slide.offsetLeft, behavior: "instant" });
    setPosition(index);
  }

  function pointerDown(event: PointerEvent<HTMLDivElement>) {
    if (!event.isPrimary || event.button !== 0) return;
    suppressClick.current = false;
    if (photos.length < 2 || event.pointerType !== "mouse") return;
    gesture.current = {
      pointerId: event.pointerId, x: event.clientX, scrollLeft: event.currentTarget.scrollLeft, dragging: false,
    };
  }

  function pointerMove(event: PointerEvent<HTMLDivElement>) {
    const active = gesture.current;
    if (!active || active.pointerId !== event.pointerId) return;
    const distance = event.clientX - active.x;
    const track = event.currentTarget;
    if (!active.dragging) {
      if (!photoDragStarted(distance)) return;
      active.dragging = true;
      suppressClick.current = true;
      track.setPointerCapture(event.pointerId);
      track.dataset.dragging = "true";
    }
    track.scrollTo({ left: active.scrollLeft - distance, behavior: "instant" });
  }

  function pointerEnd(event: PointerEvent<HTMLDivElement>) {
    const active = gesture.current;
    if (!active || active.pointerId !== event.pointerId) return;
    gesture.current = null;
    if (!active.dragging) return;
    const track = event.currentTarget;
    const target = nearestReadingSlide(track);
    delete track.dataset.dragging;
    go(track, target);
  }

  return (
    <section className={s.readingCarousel} aria-label="첨부한 사진" aria-roledescription="캐러셀">
      <div className={`${s.track} ${s.readingTrack}`} tabIndex={0} role="group" aria-label="사진 목록"
        onPointerDown={pointerDown} onPointerMove={pointerMove} onPointerUp={pointerEnd}
        onPointerCancel={pointerEnd} onLostPointerCapture={pointerEnd}
        onPointerLeave={(event) => { if (!gesture.current?.dragging) pointerEnd(event); }}
        onDragStart={(event) => event.preventDefault()}
        onClickCapture={(event) => {
          if (event.detail > 0 && suppressClick.current) {
            event.stopPropagation();
            suppressClick.current = false;
          }
        }}
        onKeyDown={(event) => {
          if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
          event.preventDefault();
          const index = clampSlide(current + (event.key === "ArrowLeft" ? -1 : 1), photos.length);
          if (current === index) return;
          const track = event.currentTarget;
          go(track, index);
          if (event.target !== track) {
            track.children[index]?.querySelector("button")?.focus({ preventScroll: true });
          }
        }}
        onScroll={(event) => {
          if (!gesture.current?.dragging) setPosition(nearestReadingSlide(event.currentTarget));
        }}>
        {photos.map((photo, index) => {
          const alt = `${index + 1}번째 사진`;
          const image = renderPhoto?.(photo.src, index) ?? <AttachmentPhoto src={photo.src} alt={alt} className={s.photo} draggable={false} />;
          return (
            <div key={photo.id} className={s.slide} role="group" aria-roledescription="슬라이드"
              aria-label={photoPositionText(index, photos.length)}>
              {onPhotoOpen ? (
                <button type="button" className={s.enlarge} aria-label={`${alt} 크게 보기`}
                  aria-haspopup="dialog" tabIndex={current === index ? 0 : -1}
                  onClick={(event) => onPhotoOpen(index, event.currentTarget)}>{image}</button>
              ) : image}
            </div>
          );
        })}
      </div>
      {photos.length > 1 && <div className={s.readingPagination} aria-hidden="true">
        {photos.map((photo, index) => <span key={photo.id} data-current={index === current} />)}
      </div>}
      <span className="visually-hidden" role="status">{photoPositionText(current, photos.length)}</span>
    </section>
  );
}
