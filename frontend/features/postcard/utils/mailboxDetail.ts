import { mailboxRequestFailure, type ServerPostcard } from "../api/postcardApi.ts";

const pollInterval = 3000;
export const retryPostcardParam = "retryPostcardId";

export const postcardStatusLabel = { PROCESSING: "만드는 중", COMPLETED: "완성", FAILED: "생성 실패" };

export function mailboxDetailView(card: ServerPostcard, composePath: string) {
  const label = postcardStatusLabel[card.status];
  switch (card.status) {
    case "PROCESSING":
      return { kind: card.status, label } as const;
    case "COMPLETED":
      return { kind: card.status, label, card, imageAlt: "완성된 엽서 그림" } as const;
    case "FAILED":
      return {
        kind: card.status,
        label,
        message: card.errorMessage ?? "엽서를 만들지 못했어요.",
        recreate: { href: `${composePath}?${retryPostcardParam}=${card.postcardId}`, label: "다시 만들기" },
      } as const;
  }
}

function mailboxDetailFailure(cause: unknown) {
  const failure = mailboxRequestFailure(cause, "엽서를 불러오지 못했어요.");
  return failure.kind === "message" ? { ...failure, retryLabel: "다시 불러오기" } : failure;
}
export type MailboxDetailFailure = ReturnType<typeof mailboxDetailFailure>;

export function watchPostcard({
  load, signal, current, onCard, onFailure, refreshUsage,
}: {
  load: (signal: AbortSignal) => Promise<ServerPostcard>;
  signal: AbortSignal;
  current: () => boolean;
  onCard: (card: ServerPostcard) => void;
  onFailure: (failure: MailboxDetailFailure) => void;
  refreshUsage: () => void;
}) {
  let timer: ReturnType<typeof setTimeout> | undefined;
  signal.addEventListener("abort", () => clearTimeout(timer), { once: true });

  async function poll() {
    if (signal.aborted || !current()) return;
    let card: ServerPostcard;
    try {
      card = await load(signal);
    } catch (cause) {
      onFailure(mailboxDetailFailure(cause));
      return;
    }

    // 응답을 받은 뒤에만 다음 조회를 예약해 같은 상세의 조회가 겹치지 않게 한다.
    if (signal.aborted || !current()) return;
    onCard(card);
    if (card.status === "PROCESSING") timer = setTimeout(() => void poll(), pollInterval);
    if (card.status === "FAILED") refreshUsage();
  }

  void poll();
}
