import type { ServerPet } from "../../pet/types/ServerPet.ts";
import type { PostcardApi, PostcardPage, PostcardUsage } from "../api/postcardApi.ts";

export function mailboxRoute(pathname: string, petId: string) {
  const garden = `/pets/${petId}/garden`;
  const mailbox = `${garden}/mailbox`;
  const path = pathname.replace(/\/$/, "");
  if (path === `${garden}/postcards/new` || path === `${mailbox}/new`) return "compose";
  if (path === mailbox || path.startsWith(`${mailbox}/`)) return "mailbox";
  return null;
}

export function mailboxAccess({ accessRole, mode }: Pick<ServerPet, "accessRole" | "mode">) {
  if (accessRole !== "OWNER") {
    return { kind: "family", notice: "엽서는 아이의 보호자만 만들 수 있어요." } as const;
  }
  if (mode !== "GARDEN") {
    return { kind: "active", notice: "우체통은 정원에서 이용해요" } as const;
  }
  return { kind: "mailbox" } as const;
}

export function mailboxUsageView(usage: PostcardUsage) {
  return {
    showBeta: usage.beta === true,
    remainingToday: usage.remainingToday,
    dailyLimit: usage.dailyLimit,
    remainingLabel: `오늘 내 남은 횟수 ${usage.remainingToday}장`,
    limitNotice: usage.remainingToday === 0
      ? "오늘 내 한도를 모두 써서 더 만들 수 없어요"
      : "서비스 전체 한도가 차면 남은 횟수가 있어도 만들 수 없어요",
  };
}

export function canRetryPostcardRequest(remainingToday?: number) {
  return remainingToday !== 0;
}

export function loadMailboxUsage(
  access: ReturnType<typeof mailboxAccess>["kind"],
  petId: string,
  api: Pick<PostcardApi, "usage">,
  signal?: AbortSignal,
) {
  if (access === "mailbox") return api.usage(petId, signal).then(mailboxUsageView);
}

export function appendMailboxPage(current: PostcardPage | undefined, next: PostcardPage): PostcardPage {
  if (!current) return next;
  return { items: [...current.items, ...next.items], nextCursor: next.nextCursor };
}

export function mailboxNextCursor(page: PostcardPage | undefined) {
  return page?.nextCursor ?? undefined;
}

export function removeFromMailbox(page: PostcardPage | undefined, postcardId: number) {
  if (!page) return page;
  return { ...page, items: page.items.filter((card) => card.postcardId !== postcardId) };
}
