import type { DiaryReadEntry, DiaryReadPage } from "../types/DiaryRead.ts";
import type { DiaryCard } from "../types/DiaryCard.ts";
import type { DiaryEntry } from "../types/DiaryEntry.ts";

export function diaryReadRoute(path: string, petId: string) {
  const base = `/pets/${petId}`;
  if (path === `${base}/diary`) return { kind: "list" as const };
  if (path === `${base}/calendar`) return { kind: "calendar" as const };
  const id = path.startsWith(`${base}/diary/`) ? path.slice(`${base}/diary/`.length) : "";
  return /^[1-9]\d*$/.test(id) ? { kind: "detail" as const, diaryId: id } : null;
}
export function diaryCard(entry: DiaryReadEntry): DiaryCard {
  const image = entry.attachments.find((file) => file.type === "IMAGE" && file.available && (file.thumbnailUrl || file.contentUrl));
  return { id: entry.diaryId, petId: entry.petId, title: entry.title || "제목 없는 일기", date: entry.recordedDate,
    author: entry.author.displayName.trim() || "작성자 미상", photoUrl: image?.thumbnailUrl ?? image?.contentUrl ?? undefined,
    voice: !image && entry.attachments.some((file) => file.type === "AUDIO") };
}

export function demoDiaryCard(record: DiaryEntry, currentAuthor?: { id: string; nickname: string }): DiaryCard {
  return {
    id: record.id, petId: record.petId, title: record.title || "제목 없는 일기", date: record.recordedDate,
    author: record.authorName?.trim() || (record.authorId === currentAuthor?.id ? currentAuthor?.nickname : undefined) || "작성자 미상",
    photoUrl: record.photoUrl || record.attachments?.find(file => file.type === "PHOTO")?.url,
    voice: record.type === "VOICE",
  };
}
export function appendDiaryPage(previous: DiaryReadEntry[], page: DiaryReadPage) {
  const ids = new Set(previous.map((item) => item.diaryId));
  return [...previous, ...page.items.filter((item) => { if (ids.has(item.diaryId)) return false; ids.add(item.diaryId); return true; })];
}
