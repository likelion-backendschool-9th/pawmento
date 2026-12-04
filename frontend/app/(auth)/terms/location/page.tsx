import type { Metadata } from "next";
import { LegalDocumentView } from "@/features/legal/components/LegalDocumentView";
import { LOCATION_TERMS } from "@/features/legal/locationTerms";

export const metadata: Metadata = { title: "위치정보 이용약관" };

export default function Page() {
  return <LegalDocumentView doc={LOCATION_TERMS} />;
}
