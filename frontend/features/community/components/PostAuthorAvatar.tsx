"use client";

import Image from "next/image";
import { useState } from "react";
import { Icon } from "@/components/Icon";
import styles from "./PostDetail.module.css";

export function PostAuthorAvatar({ photoUrl }: { photoUrl: string | null }) {
  return (
    <span className={styles.authorAvatar} aria-hidden="true">
      {photoUrl ? <AvatarPhoto key={photoUrl} src={photoUrl} /> : <Icon name="user" size={16} />}
    </span>
  );
}

function AvatarPhoto({ src }: { src: string }) {
  const [failed, setFailed] = useState(false);
  if (failed) return <Icon name="user" size={16} />;

  return <Image src={src} alt="" fill sizes="32px" unoptimized onError={() => setFailed(true)} />;
}
