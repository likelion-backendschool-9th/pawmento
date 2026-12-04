// 가입·동의 화면이 쓰는 동의 정책과 판단 함수. 화면과 떼어 두어 테스트한다 (#506-R1·R2)

export type ConsentPolicyItem = { item: string; version: number; required: boolean; path: string | null };
export type ConsentPolicy = { version: number; items: ConsentPolicyItem[] };
// 가입 요청에 함께 보내는 값. version은 항목 버전이 아니라 묶음 버전이다
export type SignUpConsent = { version: number; agreed: string[] };

// 서버는 항목 이름만 주므로 화면 문구는 여기서 붙인다. 모르는 항목은 이름을 그대로 보인다
const CONSENT_LABELS: Record<string, string> = {
  TERMS_OF_SERVICE: "서비스 이용약관 동의",
  PRIVACY: "개인정보 수집·이용 동의",
  AGE_14: "만 14세 이상입니다",
  LOCATION: "위치정보 이용약관 동의",
};

// 체험 가입은 서버를 부르지 않으므로 지금 정책과 같은 목록을 보여 준다. 서버로 보내지 않는다
export const DEMO_CONSENT_POLICY: ConsentPolicy = {
  version: 1,
  items: [
    { item: "TERMS_OF_SERVICE", version: 1, required: true, path: "/terms/service" },
    { item: "PRIVACY", version: 1, required: true, path: "/terms/privacy" },
    { item: "AGE_14", version: 1, required: true, path: null },
    { item: "LOCATION", version: 1, required: false, path: "/terms/location" },
  ],
};

export function consentLabel(item: ConsentPolicyItem) {
  return `${item.required ? "(필수)" : "(선택)"} ${CONSENT_LABELS[item.item] ?? item.item}`;
}

// 필수 항목을 모두 체크했으면 가입할 수 있다 (#506-S11)
export function requiredAgreed(policy: ConsentPolicy, checked: ReadonlySet<string>) {
  return policy.items.every((item) => !item.required || checked.has(item.item));
}

// 위치정보 동의 요청에 보낼 버전. 묶음 버전이 아니라 정책의 LOCATION 항목 버전이다 (#506-S14). 정책에 없으면 null
export function locationConsentVersion(policy: ConsentPolicy): number | null {
  return policy.items.find((item) => item.item === "LOCATION")?.version ?? null;
}

export function allAgreed(policy: ConsentPolicy, checked: ReadonlySet<string>) {
  return policy.items.every((item) => checked.has(item.item));
}

export function toggleItem(checked: ReadonlySet<string>, item: string): ReadonlySet<string> {
  const next = new Set(checked);
  if (next.has(item)) next.delete(item);
  else next.add(item);
  return next;
}

// 전체 동의: 모두 체크돼 있으면 모두 끄고, 하나라도 비어 있으면 모두 켠다 (#506-S11)
export function toggleAll(policy: ConsentPolicy, checked: ReadonlySet<string>): ReadonlySet<string> {
  return allAgreed(policy, checked) ? new Set() : new Set(policy.items.map((item) => item.item));
}

// 체크한 항목을 정책 순서대로 보낸다 (#506-S2)
export function toSignUpConsent(policy: ConsentPolicy, checked: ReadonlySet<string>): SignUpConsent {
  return { version: policy.version, agreed: policy.items.map((item) => item.item).filter((item) => checked.has(item)) };
}

const DEFAULT_RETURN_TO = "/home";

// 동의 화면 주소. 동의한 뒤 원래 가려던 곳으로 돌아가도록 주소를 담는다 (#506-S12)
export function consentPath(returnTo: string) {
  return `/consent?returnTo=${encodeURIComponent(returnTo)}`;
}

// 동의한 뒤 돌아갈 주소. 다른 사이트(//, \, https://)와 동의 화면 자신은 받지 않고 홈으로 보낸다
export function safeReturnTo(value: string | null) {
  if (!value || !value.startsWith("/") || value.startsWith("//") || value.includes("\\")) return DEFAULT_RETURN_TO;
  if (value === "/consent" || value.startsWith("/consent?")) return DEFAULT_RETURN_TO;
  return value;
}
