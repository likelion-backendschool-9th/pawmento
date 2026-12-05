"use client";
import Image from "next/image";
import { useEffect, useLayoutEffect, useRef } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import { GardenMemoryDialog, type GardenMemoryDialogHandle } from "@/features/garden/components/GardenMemoryDialog";
import type { Pet } from "../types/Pet";
import s from "./GardenSky.module.css";
import sheet from "@/features/garden/components/GardenSheet.module.css";
import { gardenGuide } from "../hooks/gardenGuidePreference";

// Spread targets through the sky between the introduction and the garden.
const lights = [
  { x: 14, y: 10, angle: -38, size: 29, beat: 2.1 },
  { x: 72, y: 4, angle: 28, size: 24, beat: 2.7 },
  { x: 46, y: 29, angle: -12, size: 31, beat: 1.8 },
  { x: 88, y: 31, angle: 57, size: 23, beat: 2.4 },
  { x: 23, y: 47, angle: -65, size: 26, beat: 2.2 },
  { x: 54, y: 55, angle: 18, size: 29, beat: 1.9 },
  { x: 13, y: 72, angle: -24, size: 22, beat: 2.8 },
  { x: 80, y: 65, angle: 69, size: 28, beat: 2.5 },
  { x: 50, y: 91, angle: -49, size: 24, beat: 2.3 },
  { x: 29, y: 97, angle: 36, size: 25, beat: 2.6 },
];
const stars = [
  [12, 8], [43, 5], [78, 12], [30, 20], [66, 23], [89, 30],
  [17, 36], [48, 31], [74, 41], [36, 46], [57, 53], [84, 58],
  [9, 56], [26, 60], [62, 16], [52, 39], [22, 13], [92, 49],
];
// 하늘·나비 배치와 정원 첫 안내만 맡는다. 나비를 누르면 features/garden의 기억 모달을 연다(#692)
export function GardenSky({ pet }: { pet: Pick<Pet, "id" | "name" | "photoUrl"> }) {
  const memory = useRef<GardenMemoryDialogHandle>(null);
  const guide = useRef<HTMLDialogElement>(null);
  const intro = useRef<HTMLDivElement>(null);
  const butterflies = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const node = intro.current;
    if (!node) return;
    const placeButterflies = () => butterflies.current?.style.setProperty(
      "--intro-bottom", `${node.offsetTop + node.offsetHeight}px`,
    );
    placeButterflies();
    const observer = new ResizeObserver(placeButterflies);
    observer.observe(node);
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    if (gardenGuide.shouldShow() && !guide.current?.open)
      guide.current?.showModal();
  }, []);
  function closeGuide() {
    gardenGuide.finish();
    guide.current?.close();
  }
  function reveal() {
    memory.current?.reveal();
  }
  return (
    <>
      <section
        className={s.sky}
        aria-label={`${pet.name}의 기억이 빛나는 정원`}
      >
        <div className={s.scene} aria-hidden="true">
          <GardenArtwork />
        </div>
        <div className={s.skyFlow} aria-hidden="true"><GardenArtwork /></div>
        <div className={`${s.skyFlow} ${s.skyFlowSecond}`} aria-hidden="true"><GardenArtwork /></div>
        <div className={s.atmosphere} aria-hidden="true">
          <div className={s.nebula} />
          <div className={s.starfield}>
            {stars.map(([x, y], i) => (
              <span
                key={i}
                className={s.star}
                style={{
                  left: `${x}%`,
                  top: `${y}%`,
                  width: i % 3 === 0 ? 3 : 2,
                  height: i % 3 === 0 ? 3 : 2,
                  animationDelay: `${i * -0.7}s`,
                  animationDuration: `${4 + i % 5}s`,
                }}
              />
            ))}
          </div>
        </div>
        <div className={s.intro} ref={intro}>
          <div className={s.petIdentity}>
            <span className={s.petPortrait}>
              <Photo src={pet.photoUrl} alt={`${pet.name}의 프로필 사진`} />
            </span>
            <div>
              <h1 data-long-name={pet.name.length > 10}><span>{pet.name}</span><span>의 기억 정원</span></h1>
              <p className={s.welcome}>함께한 순간은, 언제나 여기.</p>
            </div>
          </div>
          <button
            type="button"
            className={s.guideButton}
            aria-label="정원 이용 안내 다시 보기"
            onClick={() => guide.current?.showModal()}
          >
            <Icon name="question" size={18} />
          </button>
        </div>
        <div className={s.butterflies} ref={butterflies}>
          {lights.map((point, i) => (
            <button
              key={i}
              type="button"
              className={s.butterfly}
              style={{
                left: `${point.x}%`,
                top: `${point.y}%`,
                animationDelay: `${i * -0.8}s`,
              }}
              onClick={reveal}
              aria-label={`${i + 1}번째 나비, 기억 한 조각 열기`}
            >
              <span className={s.butterflyFloat} aria-hidden="true" style={{ animationDelay: `${i * -0.6}s`, animationDuration: `${4 + i % 4}s` }}>
                <span className={s.wings} style={{ width: point.size, height: point.size, transform: `rotate(${point.angle}deg)` }}>
                  <Image src="/images/garden-butterfly.png" alt="" width={40} height={40} className={s.wingLeft} style={{ animationDelay: `${i * -0.3}s`, animationDuration: `${point.beat}s` }} />
                  <Image src="/images/garden-butterfly.png" alt="" width={40} height={40} className={s.wingRight} style={{ animationDelay: `${i * -0.3}s`, animationDuration: `${point.beat}s` }} />
                </span>
              </span>
            </button>
          ))}
        </div>
        <div className={s.homeAction}>
          <button type="button" onClick={reveal}>
            <span className={s.actionSpark} aria-hidden="true">✧</span>
            기억 한 조각 만나기
            <span aria-hidden="true">↗</span>
          </button>
        </div>
      </section>
      <dialog
        ref={guide}
        className={`${sheet.sheet} ${s.guide}`}
        aria-labelledby="garden-guide-title"
        onClose={() => gardenGuide.finish()}
        onCancel={() => gardenGuide.finish()}
        onClick={(event) => {
          if (event.target === event.currentTarget) closeGuide();
        }}
      >
        <button
          type="button"
          className={`icon-button ${s.guideClose}`}
          aria-label="정원 안내 닫기"
          onClick={closeGuide}
        >
          <Icon name="close" />
        </button>
        <span className={s.guideSymbol} aria-hidden="true">
          <svg viewBox="0 0 40 40">
            <path
              d="M20 22C8 0 1 9 7 22c2 5 7 6 11 3-9 15 0 14 3 3 6 13 12 7 4-4 15 5 17-11 8-9-4 1-8 4-13 7Z"
              fill="currentColor"
            />
          </svg>
        </span>
        <h2 id="garden-guide-title">기억 정원을 만나보세요</h2>
        <p>
          빛나는 나비마다
          <br />
          함께 남긴 기억이 머물러 있어요.
        </p>
        <div className={s.guideSteps}>
          <p>
            <Icon name="question" size={18} />
            <span>나비를 누르면 일기나 질문의 답변이 열려요.</span>
          </p>
          <p>
            <Icon name="book" size={18} />
            <span>다른 기억을 만나거나 원문을 펼쳐 보세요.</span>
          </p>
        </div>
        <button
          type="button"
          className="button primary full"
          onClick={closeGuide}
        >
          정원 둘러보기
        </button>
      </dialog>
      <GardenMemoryDialog ref={memory} petId={pet.id} />
    </>
  );
}

function GardenArtwork() {
  return (
    <Image
      src="/images/garden-motion-base.png"
      alt=""
      fill
      sizes="(max-width: 480px) 100vw, 480px"
      loading="eager"
      className={s.art}
    />
  );
}
