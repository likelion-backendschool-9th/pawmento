export function isMine(authorId: string | null | undefined, accountId?: string | null): boolean {
  return Boolean(accountId) && authorId === accountId;
}
