import assert from "node:assert/strict";
import { register } from "node:module";
import test from "node:test";
import { ApiError } from "../lib/http/apiClient.ts";

// Node에서 화면 훅을 실행하지 않고 usePosts의 실제 오류 처리 함수만 불러온다.
const resolveClientImports = `
  let frontend;
  let usePostsUrl;
  const clientHooks = {
    "next/navigation": "useRouter",
    "@/app/AppProvider": "useApp",
    "@/features/pet/hooks/SelectedServerPet": "useOptionalSelectedPetContext",
  };

  export function initialize(options) {
    ({ frontend, usePostsUrl } = options);
  }

  export function resolve(specifier, context, nextResolve) {
    if (context.parentURL !== usePostsUrl) return nextResolve(specifier, context);
    const hook = clientHooks[specifier];
    if (hook) {
      const source = "export function " + hook + "() { throw new Error('이 테스트에서는 화면 훅을 부르지 않습니다.'); }";
      return { url: "data:text/javascript," + encodeURIComponent(source), shortCircuit: true };
    }
    if (specifier.startsWith("@/")) {
      return nextResolve(new URL(specifier.slice(2) + ".ts", frontend).href, context);
    }
    return nextResolve(specifier, context);
  }
`;

register(`data:text/javascript,${encodeURIComponent(resolveClientImports)}`, {
  data: {
    frontend: new URL("../", import.meta.url).href,
    usePostsUrl: new URL("../features/community/hooks/usePosts.ts", import.meta.url).href,
  },
});

const { communityFailure } = await import("../features/community/hooks/usePosts.ts");

test("#790-S7 인증 실패는 로그인, 반려동물 필요는 재확인, 나머지는 오류 표시만 부른다", () => {
  const cases = [
    { cause: new ApiError(401, "UNAUTHORIZED", "로그인이 필요합니다."), expected: "toLogin" },
    { cause: new ApiError(403, "PET_REQUIRED", "반려동물이 필요합니다."), expected: "recheckPet" },
    { cause: new ApiError(403, "FORBIDDEN", "권한이 없습니다."), expected: "showError" },
    { cause: new Error("요청 실패"), expected: "showError" },
  ];

  for (const { cause, expected } of cases) {
    const calls: string[] = [];
    communityFailure(cause, {
      toLogin: () => { calls.push("toLogin"); },
      recheckPet: () => { calls.push("recheckPet"); },
      showError: () => { calls.push("showError"); },
    });
    assert.deepEqual(calls, [expected], cause.message);
  }
});
