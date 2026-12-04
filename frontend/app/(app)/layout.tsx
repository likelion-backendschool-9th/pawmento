import { Suspense } from "react";
import { WalkSessionProvider } from "@/features/map/hooks/WalkSessionProvider";
import { AuthenticatedLayout } from "@/features/shell/components/AuthenticatedLayout";
export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <Suspense
      fallback={
        <main className="route-loading" role="status">
          우리의 이야기를 펼치는 중…
        </main>
      }
    >
      <WalkSessionProvider><AuthenticatedLayout>{children}</AuthenticatedLayout></WalkSessionProvider>
    </Suspense>
  );
}
