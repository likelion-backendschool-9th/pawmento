import { FeedScreen } from "@/features/mypage/components/FeedScreen";
export default async function Page({
  params,
}: {
  params: Promise<{ handle: string }>;
}) {
  const { handle } = await params;
  return <FeedScreen handle={handle} />;
}
