export function formatCommentDate(createdAt: string, today: Date): string {
  const date = new Date(createdAt);
  return date.toLocaleDateString("ko-KR", {
    year: date.getFullYear() === today.getFullYear() ? undefined : "numeric",
    month: "numeric",
    day: "numeric",
  });
}
