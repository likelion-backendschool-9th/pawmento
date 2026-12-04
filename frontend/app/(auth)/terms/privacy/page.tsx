import type { Metadata } from "next";
import { LegalDocumentView } from "@/features/legal/components/LegalDocumentView";
import { PRIVACY_CONSENT } from "@/features/legal/privacyConsent";

export const metadata: Metadata = { title: "개인정보 수집·이용 동의" };

export default function Page() {
  return <LegalDocumentView doc={PRIVACY_CONSENT} />;
}
