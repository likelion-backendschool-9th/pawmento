import type { Metadata } from "next";
import { LegalDocumentView } from "@/features/legal/components/LegalDocumentView";
import { SERVICE_TERMS } from "@/features/legal/serviceTerms";

export const metadata: Metadata = { title: "서비스 이용약관" };

export default function Page() {
  return <LegalDocumentView doc={SERVICE_TERMS} />;
}
