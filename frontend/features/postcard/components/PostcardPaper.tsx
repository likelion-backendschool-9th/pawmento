"use client";
import { useState, type ReactNode } from "react";
import { Icon } from "@/components/Icon";
import { Photo } from "@/components/Photo";
import type { Postcard } from "@/features/postcard/types/Postcard";
import s from "./PostcardPaper.module.css";

export function PostcardPaper({
  card,
  petName,
  recordedDate,
  sourceAction,
}: {
  card: Postcard;
  recordedDate?: string;
  sourceAction?: ReactNode;
  petName: string;
}) {
  return (
    <PostcardPaperLayout
      card={card}
      recordedDate={recordedDate}
      sourceAction={sourceAction}
      petName={petName}
      illustrated={Boolean(card.demoArtwork)}
      imageUrl={card.imageUrl}
      imageAlt={card.demoArtwork ? "기록의 상황을 표현한 수채화 엽서 샘플" : "선택한 기록의 원본 사진"}
      note={card.demoArtwork
        ? "기록의 상황을 표현한 코기 수채화 샘플입니다. 실시간 AI 생성이나 외형 분석은 하지 않습니다."
        : "이전 방식으로 만든 사진 엽서입니다. 새 엽서는 랜덤 기록과 수채화 샘플로 구성됩니다."}
    />
  );
}

export function PostcardPaperLayout({
  card,
  petName,
  illustrated,
  imageUrl,
  imageAlt,
  artworkStatus,
  recordedDate,
  sourceAction,
  aiGenerated,
  note,
}: {
  card: Pick<Postcard, "title" | "text" | "createdAt">;
  petName: string;
  illustrated: boolean;
  imageUrl?: string;
  imageAlt: string;
  artworkStatus?: ReactNode;
  recordedDate?: string;
  sourceAction?: ReactNode;
  aiGenerated?: boolean;
  note?: string;
}) {
  const [back, setBack] = useState(false);
  const [turned, setTurned] = useState(false);
  const date = (recordedDate ?? card.createdAt).slice(0, 10);
  function turn(next: boolean) {
    if (next === back) return;
    setTurned(true);
    setBack(next);
  }
  return (
    <section className={s.stationery} aria-label="기억 엽서">
      <div className={s.toolbar}>
        <span>
          POSTCARD <small>한 장에 담은 우리의 계절</small>
        </span>
        <div role="group" aria-label="엽서 면 선택">
          <button
            type="button"
            aria-pressed={!back}
            onClick={() => turn(false)}
          >
            그림 앞면
          </button>
          <button
            type="button"
            aria-pressed={back}
            onClick={() => turn(true)}
          >
            편지 뒷면
          </button>
        </div>
      </div>
      <div className={s.stage}>
        <article
          key={back ? "back" : "front"}
          data-turned={turned}
          className={`${s.paper} ${back ? s.back : s.front}`}
          aria-label={back ? "엽서 뒷면" : "엽서 앞면"}
        >
          {back ? (
            <>
              <div className={s.letter}>
                <span className={s.kicker}>DEAR, OUR PRECIOUS DAYS</span>
                <h2>{card.title}</h2>
                <p>{card.text}</p>
                <small>
                  {date.replaceAll("-", ". ")} · {recordedDate ? "기록 날짜" : "엽서 날짜"}
                </small>
                {aiGenerated && <p className={s.aiLabel}>AI가 기록을 바탕으로 재구성한 엽서</p>}
                {sourceAction}
              </div>
              <div className={s.address}>
                <div className={s.postage} aria-label="발자국 기념 우표와 소인">
                  <span className={s.postmark}>
                    PAWMENTO
                    <br />
                    <small>MEMORY POST</small>
                    <br />
                    {date}
                  </span>
                  <span className={s.stamp}>
                    <Icon name="paw" size={31} />
                    <small>기억 우편</small>
                  </span>
                </div>
                <div className={s.recipient}>
                  <small>TO.</small>
                  <strong>{petName}와 함께한 소중한 날들에게</strong>
                  <span />
                  <span />
                  <small>FROM.</small>
                  <strong>우리의 기억을 간직하는 나</strong>
                </div>
                <span className={s.postcode} aria-label="장식용 우편번호 칸">
                  □ □ □ □ □
                </span>
              </div>
            </>
          ) : (
            <>
              <div
                className={`${s.frontArt} ${illustrated ? s.illustrated : ""}`}
              >
                {imageUrl ? (
                  <div className={illustrated ? s.scenePainting : s.photoMount}>
                    <Photo src={imageUrl} alt={imageAlt} />
                  </div>
                ) : (
                  artworkStatus ?? <Icon name="leaf" size={48} />
                )}
                <span className={s.frontNote}>a little memory, forever</span>
              </div>
              <div className={s.caption}>
                <div>
                  <span>{recordedDate ? "기록 날짜" : "엽서 날짜"}</span>
                  <h2>{card.title}</h2>
                </div>
                <small>
                  {date.replaceAll("-", ". ")}
                  <br />
                  PawMento
                </small>
              </div>
            </>
          )}
        </article>
      </div>
      <div className={s.under}>
        <span>{back ? "02 / 02 · 편지와 주소" : "01 / 02 · 추억의 그림"}</span>
        <button type="button" onClick={() => turn(!back)}>
          <Icon name="shuffle" size={16} />
          엽서 뒤집기
        </button>
      </div>
      {note && <p className={s.note}>{note}</p>}
    </section>
  );
}
