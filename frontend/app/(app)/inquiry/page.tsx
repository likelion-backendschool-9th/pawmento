import { InquiryScreen } from "@/features/mypage/components/InquiryScreen";
import { LOCATION_WITHDRAWAL_OPEN, LOCATION_WITHDRAWAL_QUERY } from "@/features/inquiry/utils/inquiryForm";

// 전용 접수를 연 뒤에는 `/inquiry?category=location`으로 위치 철회 유형을 미리 고를 수 있다 (#956-R6).
export default async function Page({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const { category } = await searchParams;
  return <InquiryScreen initialCategory={LOCATION_WITHDRAWAL_OPEN && category === LOCATION_WITHDRAWAL_QUERY ? "LOCATION_WITHDRAWAL" : undefined} />;
}
