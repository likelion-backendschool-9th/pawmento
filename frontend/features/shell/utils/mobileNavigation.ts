// Five destinations: diary, mode-specific map/mailbox, profile home, community, and feed.
export const MOBILE_NAV_LIMIT = 4;

export function mobileNavLinks<T>(links: readonly T[], lastLink: T): T[] {
  return [...links.slice(0, MOBILE_NAV_LIMIT), lastLink];
}
