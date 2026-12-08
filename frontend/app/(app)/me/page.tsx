import { Suspense } from "react";
import { FeedScreen } from "@/features/mypage/components/FeedScreen";
import { LifeStatus } from "@/features/shell/components/LifeUi";
export default function Page() {
  return (
    <Suspense fallback={<LifeStatus loading />}>
      <FeedScreen />
    </Suspense>
  );
}
