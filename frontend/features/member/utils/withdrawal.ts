import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { Account, WithdrawalConfirmation, WithdrawalRequest } from "../types/account.ts";

// 탈퇴 창이 요청 하나를 마친 뒤의 다음 단계 (#701-S2~S5)
// - withdrawn: 204. 로그인 상태를 비우고 첫 화면으로 간다
// - rejected: 서버가 거절했다(본인 확인 틀림 등). 창을 연 채 입력을 두고 서버 문구를 보인다
// - unconfirmed: 결과를 확인하지 못했다. 로그인 상태를 정리하고 첫 화면에서 다시 로그인하게 한다.
//   signOut이 true면 지금 쿠키가 다른 회원의 것이라(다른 탭에서 계정을 바꿈) 그 로그인도 끝낸다
// - accountChanged: 다른 탭에서 계정이 바뀌어 서버가 거절했다. 탈퇴되지 않았고, 지금 계정을 다시 읽는다 (#155-S27)
// - notWithdrawn: 세션이 그대로라 탈퇴되지 않았다. 다시 시도하면 탈퇴 요청을 다시 보낸다
// - checkFailed: 세션 확인도 실패했다. 다시 시도하면 세션 확인부터 한다
export type WithdrawalStep =
  | { status: "withdrawn" }
  | { status: "rejected"; message: string }
  | { status: "unconfirmed"; message: string; signOut: boolean }
  | { status: "accountChanged"; message: string }
  | { status: "notWithdrawn"; message: string }
  | { status: "checkFailed"; message: string };

type WithdrawalDependencies = {
  withdraw(request: WithdrawalRequest): Promise<void>;
  // 401이면 null을 돌려주는 회원 조회
  current(): Promise<Account | null>;
};

export const WITHDRAWAL_UNCONFIRMED = "탈퇴 결과를 확인하지 못했어요. 다시 로그인해 주세요.";

// 탈퇴 창 하나가 쓰는 제출기. 응답 전에 다시 누르면 요청을 보내지 않고 null을 돌려준다 (#701-S5)
export function createWithdrawal(dependencies: WithdrawalDependencies) {
  let pending = false;
  return async (input: WithdrawalInput): Promise<WithdrawalStep | null> => {
    if (pending) return null;
    pending = true;
    try {
      return await submit(dependencies, input);
    } finally {
      pending = false;
    }
  };
}

// checkOnly가 true면 탈퇴 요청을 보내지 않고 세션 확인만 다시 한다(앞선 세션 확인이 실패한 뒤의 다시 시도, #701-S5)
type WithdrawalInput = { memberId: string; confirmation: WithdrawalConfirmation; checkOnly: boolean };

async function submit(dependencies: WithdrawalDependencies, input: WithdrawalInput): Promise<WithdrawalStep> {
  if (!input.checkOnly) {
    try {
      await dependencies.withdraw({ memberId: input.memberId, confirmation: input.confirmation });
      return { status: "withdrawn" };
    } catch (cause) {
      if (cause instanceof ApplicationError && cause.code === "WITHDRAWAL_REJECTED")
        return { status: "rejected", message: cause.message };
      if (cause instanceof ApplicationError && cause.code === "WITHDRAWAL_ACCOUNT_CHANGED")
        return { status: "accountChanged", message: cause.message };
      // 네트워크 오류·401·5xx는 서버에서 탈퇴가 끝났는데 응답만 못 받았을 수 있어 세션을 다시 확인한다
    }
  }
  let account: Account | null;
  try {
    account = await dependencies.current();
  } catch {
    return { status: "checkFailed", message: "연결을 확인한 뒤 다시 시도해 주세요." };
  }
  // 401은 탈퇴가 끝났을 수도, 요청 전에 토큰이 만료됐을 수도 있어 결과를 정하지 않는다. 다시 로그인하면 서버가 알려 준다
  if (!account) return { status: "unconfirmed", message: WITHDRAWAL_UNCONFIRMED, signOut: false };
  if (account.id !== input.memberId) return { status: "unconfirmed", message: WITHDRAWAL_UNCONFIRMED, signOut: true };
  return { status: "notWithdrawn", message: "탈퇴하지 못했어요. 다시 시도해 주세요." };
}
