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
      ? <Image key={src} src={src} alt="" fill sizes="80px" unoptimized draggable={false} onError={() => setFailed(src)} />
      : <Icon name="heart" size={24} />}
  </span>;
}
