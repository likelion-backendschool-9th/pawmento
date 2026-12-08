"use client";
import Image from "next/image";
import { useState } from "react";
import { Photo } from "@/components/Photo";
import { Icon } from "@/components/Icon";
import type { Pet } from "../../pet/types/Pet";

export type NavigationPet = Pick<Pet, "id" | "mode"> & Partial<Pick<Pet, "name" | "photoUrl">> & {
  profilePhoto?: { thumbnailUrl: string } | null;
};
export function NavPetPortrait({ pet, className }: { pet?: NavigationPet; className: string }) {
  const [failed, setFailed] = useState<string>();
  const src = pet?.profilePhoto?.thumbnailUrl ?? pet?.photoUrl;
  const reference = src?.startsWith("reference:") || src === "/images/bori.jpg";
  return <span className={className} aria-hidden="true">
    {reference ? <Photo src={src} alt="" /> : src && failed !== src
      // 원본 비율로 저장된 사진을 원 안에 잘라 채운다. 쓰는 곳의 CSS에 맡기면 빠진 화면에서 찌그러진다
      ? <Image key={src} src={src} alt="" fill sizes="80px" unoptimized draggable={false} style={{ objectFit: "cover" }} onError={() => setFailed(src)} />
      : <Icon name="heart" size={24} />}
  </span>;
}
