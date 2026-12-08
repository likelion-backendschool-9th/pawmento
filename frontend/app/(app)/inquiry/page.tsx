import { InquiryScreen } from "@/features/mypage/components/InquiryScreen";
import { LOCATION_WITHDRAWAL_OPEN, LOCATION_WITHDRAWAL_QUERY } from "@/features/inquiry/utils/inquiryForm";

// 약관·정책 화면의 철회 카드는 `/inquiry?category=location`으로 위치 철회 유형을 골라 둔 채 연다 (#956-R6).
// 접수를 열기 전(LOCATION_WITHDRAWAL_OPEN이 false)에는 이 값을 무시하고 기본 유형으로 연다
export default async function Page({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const { category } = await searchParams;
  return <InquiryScreen initialCategory={LOCATION_WITHDRAWAL_OPEN && category === LOCATION_WITHDRAWAL_QUERY ? "LOCATION_WITHDRAWAL" : undefined} />;
}
