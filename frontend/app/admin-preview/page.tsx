import { Suspense } from "react";
import { notFound } from "next/navigation";
import { AdminPreview } from "@/features/admin/components/AdminPreview";

export default function Page() {
  if (process.env.NODE_ENV !== "development" || process.env.NEXT_PUBLIC_PAWMENTO_MOCK !== "1") {
    notFound();
  }

  return <Suspense fallback={<main className="route-loading" role="status">관리자 화면을 준비하고 있어요…</main>}>
    <AdminPreview />
  </Suspense>;
}
