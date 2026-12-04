import type { Metadata } from "next";
import { LegalDocumentView } from "@/features/legal/components/LegalDocumentView";
import { PRIVACY_POLICY } from "@/features/legal/privacyPolicy";

export const metadata: Metadata = { title: "개인정보 처리방침" };

export default function Page() {
  return <LegalDocumentView doc={PRIVACY_POLICY} />;
}
