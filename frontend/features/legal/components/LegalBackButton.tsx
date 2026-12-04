"use client";
import { useRouter } from "next/navigation";

// 설정에서 같은 창으로 왔으면 뒤로, 가입 화면에서 새 탭으로 열었거나 주소로 바로 왔으면 처음 화면으로 간다.
// 홈 화면에 설치한 앱(display: standalone)은 브라우저 뒤로 버튼이 없어 이 버튼이 필요하다 (#637 리뷰)
export function LegalBackButton() {
  const router = useRouter();
  return (
    <button
      type="button"
      className="text-link"
      onClick={() => {
        if (window.history.length > 1) router.back();
        else router.push("/");
      }}
    >
      ← 돌아가기
    </button>
  );
}
