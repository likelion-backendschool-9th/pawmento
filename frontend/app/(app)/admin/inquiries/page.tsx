import { LifeEmpty } from "@/features/shell/components/LifeUi";

// 서버 관리자 계정은 AuthenticatedLayout이 이 주소를 AdminWorkspace의 문의 관리로 연다.
// 이 페이지는 데모 계정에서만 보인다. 데모 문의는 서버에 저장되지 않아 볼 문의가 없으므로 안내만 한다 (#984, PR #988 리뷰)
export default function Page() {
  return (
    <LifeEmpty
      title="문의 관리는 서버 관리자 계정에서 열려요"
      body="데모 계정에서 보낸 문의는 서버에 저장되지 않아 관리할 문의가 없어요."
      href="/admin/reports"
      action="신고 처리"
    />
  );
}
