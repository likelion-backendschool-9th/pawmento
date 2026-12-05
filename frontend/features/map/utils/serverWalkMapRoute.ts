export function serverWalkMapRoute(pathname: string) {
  const match = /^\/pets\/([1-9]\d*)\/map\/(walk|walks)(?:\/(\d{4}-\d{2}-\d{2}))?$/.exec(pathname);
  if (!match || (match[2] === "walk" && match[3])) return null;
  return {
    petId: match[1],
    view: match[2] === "walk" ? "outing" as const : "walks" as const,
    date: match[3] ?? null,
  };
}
