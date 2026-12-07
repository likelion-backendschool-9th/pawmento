import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { messageOf } from "../../shell/utils/presentation.ts";

export type PetRemovalError = {
  status: "login-required" | "forbidden" | "missing" | "conflict" | "unconfirmed" | "list-unconfirmed" | "lost-list-unconfirmed";
  message: string;
};

// 마지막 반려동물이면 가족 유무로 삭제와 가족 승계를 나눠 확인한다 (#708-R1)
export type LastPetRemoval = "delete" | "transfer";

type SelectionState = { status: string; requestedId: string | null };
type SelectionSource = {
  getSnapshot: () => SelectionState;
  getEntrySnapshot: () => { pending: boolean };
  subscribe: (fn: () => void) => () => void;
  reenter: () => Promise<unknown>;
};

// 제거한 아이와 상관없는 선택이다. 다른 아이를 확인해 뒀거나(ready), 여러 마리라 고르지 않았거나,
// 다른 아이를 확인하는 중이면(‘이 아이와 기록하기’) 그 조회를 그대로 두고 관리 목록만 다시 읽는다 (#870-S1, #887 리뷰)
function keepsSelection(state: SelectionState, removedId: string) {
  if (state.status === "ready") return true;
  if (state.status === "unselected") return state.requestedId === null;
  return state.status === "loading" && state.requestedId !== null && state.requestedId !== removedId;
}

// 진입 확인과 그 뒤 시작된 확인(탭 복귀 등)까지 모두 끝난 선택. enter()가 끝나도 탭 복귀 조회가 남아 있을 수 있다 (#887 리뷰).
// 고른 아이(requestedId)가 남은 unselected는 끝난 상태가 아니다. 기억한 아이가 403·404면 공통 선택이 이 상태를 잠깐 내보낸 뒤
// 남은 목록을 다시 읽는다. 탭 복귀로 시작한 복원은 진입 확인(pending)으로 잡히지 않아 상태로 가린다 (#887 재리뷰)
function selectionSettled(selection: SelectionSource) {
  const state = selection.getSnapshot();
  const restoring = state.status === "loading" || (state.status === "unselected" && state.requestedId !== null);
  return !restoring && !selection.getEntrySnapshot().pending;
}

/** 제거로 접근을 잃은 뒤 공통 선택을 정리한다 (#870-S1·S2).
 * kept: 다시 확인하지 않았다. settled: 다시 확인을 마쳤다. failed: 최신 확인이 조회 실패로 끝났다.
 * 이미 진입·탭 복귀 확인이 진행 중이면 새로 시작하지 않고 그 결과를 기다린다.
 * 실패는 enter()의 반환값이 아니라 상태로 판단한다. 여러 마리라 고르지 않은 경우도 false라서다 */
export async function recheckSelectionAfterRemoval(selection: SelectionSource, removedId: string, isCurrent: () => boolean) {
  if (keepsSelection(selection.getSnapshot(), removedId)) return "kept";
  if (selection.getSnapshot().status !== "loading") void selection.reenter();
  if (!selectionSettled(selection)) {
    await new Promise<void>((done) => {
      const stop = selection.subscribe(() => {
        if (!isCurrent() || selectionSettled(selection)) { stop(); done(); }
      });
    });
  }
  return selection.getSnapshot().status === "error" ? "failed" : "settled";
}

// 204 뒤 공통 선택을 다시 확인하지 못했다. 제거 요청은 다시 보내지 않고 '목록 다시 확인'으로 목록과 선택만 다시 확인한다 (#870-S2)
export const selectionUnconfirmed: PetRemovalError = {
  status: "list-unconfirmed",
  message: "프로필은 제거했어요. 남은 반려동물 목록을 확인하지 못했어요.",
};

// 404·권한 상실 뒤 '관리 목록 확인'에서 공통 선택을 다시 확인하지 못했다. 204를 받지 않았으므로 제거했다고 표시하지 않고,
// 다시 시도해도 '관리 목록 확인'으로 이어 간다 (#85-S25·S26, #887 리뷰)
export const lostListUnconfirmed: PetRemovalError = {
  status: "lost-list-unconfirmed",
  message: "반려동물 목록을 확인하지 못했어요. 관리 목록을 다시 확인해 주세요.",
};

const listUnavailable = "반려동물 목록을 확인하지 못했어요. 잠시 후 다시 시도해 주세요.";
// 제거는 끝났고 이동할 곳만 정하지 못한 상태다. 제거 요청을 다시 보내지 않는다 (#708-R2)
const removedListUnconfirmed: PetRemovalError = {
  status: "list-unconfirmed",
  message: "프로필은 제거했어요. 남은 반려동물 목록을 확인하지 못했어요.",
};

export function petRemovalError(cause: unknown): PetRemovalError {
  const error = cause instanceof ApplicationError ? cause : undefined;
  switch (error?.code) {
    case "UNAUTHORIZED":
      return { status: "login-required", message: "프로필을 제거하려면 로그인해 주세요." };
    case "FORBIDDEN":
      return { status: "forbidden", message: "이 반려동물의 프로필을 제거할 권한이 없어요." };
    case "NOT_FOUND":
      return { status: "missing", message: "반려동물을 찾을 수 없어요. 관리 목록을 확인해 주세요." };
    case "CONFLICT":
      return { status: "conflict", message: error.message };
    default:
      return { status: "unconfirmed", message: "제거 결과를 확인하지 못했어요. 최신 프로필을 확인해 주세요." };
  }
}

type RemovalActions = {
  isCurrent: () => boolean;
  hasFamily: () => Promise<boolean>;
  confirm: (message: string) => boolean;
  confirmLast: (kind: LastPetRemoval) => Promise<boolean>;
  listAccessiblePetIds: () => Promise<string[]>;
  deletePet: () => Promise<void>;
  getManagedPet: () => Promise<unknown>;
  getAccessiblePet: () => Promise<unknown>;
  denyAccess: () => void;
  // 남은 목록을 확인하고 공통 선택을 다시 확인할 때까지 관리 목록(/pets)을 열어 둔다 (#708-S7, #870-S2)
  holdList: () => void;
  // 접근을 잃은 아이의 카드를 목록에서 뺀다. 진행 상태와 안내는 목록 화면에 남는다 (#870)
  closeCard: () => void;
  // 0마리면 첫 시작 화면으로 가고, 남아 있으면 /pets에서 공통 선택을 다시 확인한 뒤 목록을 다시 읽는다 (#708-S6, #870-S1·S2)
  onRemoved: (destination: "/welcome" | "/pets") => void | Promise<void>;
  onReload: () => void;
  setBusy: (value: boolean) => void;
  setPreviewError: (message: string) => void;
  setFailure: (error: PetRemovalError | undefined) => void;
};

// 이동은 제거 뒤 서버에서 다시 읽은 목록으로 정한다. 0마리면 첫 시작 화면, 남아 있으면 관리 목록이다 (#708-S6)
async function moveAfterRemoval(actions: RemovalActions) {
  let remaining: string[];
  try {
    remaining = await actions.listAccessiblePetIds();
  } catch {
    if (actions.isCurrent()) actions.setFailure(removedListUnconfirmed);
    return;
  }
  if (!actions.isCurrent()) return;
  actions.setFailure(undefined);
  await actions.onRemoved(remaining.length ? "/pets" : "/welcome");
}

// 대상 접근을 잃었으면(제거 성공·대상 없음·권한 상실) 목록을 붙잡은 뒤 선택 상태를 정리하고 그 카드를 뺀다.
// 기록 중인 아이였으면 선택이 접근 상실로 바뀌어도 /pets가 확인 중 화면으로 내려가지 않는다 (#708-R2, #870-S2)
function closeLostPet(actions: RemovalActions) {
  actions.holdList();
  actions.denyAccess();
  actions.closeCard();
}

export function createPetRemovalFlow() {
  let pending = false;

  async function run(actions: RemovalActions, operation: () => Promise<void>) {
    if (pending || !actions.isCurrent()) return;
    pending = true;
    actions.setBusy(true);
    try {
      await operation();
    } finally {
      pending = false;
      if (actions.isCurrent()) actions.setBusy(false);
    }
  }

  return {
    remove(pet: { id: string; name: string }, actions: RemovalActions) {
      return run(actions, async () => {
        actions.setPreviewError("");
        actions.setFailure(undefined);
        let hasFamily: boolean;
        let petIds: string[] | undefined;
        try {
          [hasFamily, petIds] = await Promise.all([
            actions.hasFamily(),
            actions.listAccessiblePetIds().catch(() => undefined),
          ]);
        } catch (cause) {
          if (actions.isCurrent()) actions.setPreviewError(messageOf(cause));
          return;
        }
        if (!actions.isCurrent()) return;
        // 목록을 읽지 못했거나 대상이 없으면 마지막 여부를 정할 수 없어 어느 확인창도 열지 않는다 (#708-S4)
        if (!petIds?.includes(pet.id)) {
          actions.setPreviewError(listUnavailable);
          return;
        }

        if (petIds.every((id) => id === pet.id)) {
          if (!await actions.confirmLast(hasFamily ? "transfer" : "delete") || !actions.isCurrent()) return;
        } else {
          const familyStatus = hasFamily ? "현재 함께하는 가족이 있어요." : "현재 함께하는 가족이 없어요.";
          const consequence = "가족이 있으면 가장 먼저 가입한 가족이 소유권을 이어받고 기록은 그대로 남아요. "
            + "가족이 없으면 기록이 없는 경우에만 프로필이 삭제돼요.";
          if (!actions.confirm(`${pet.name} 프로필을 내 관리 목록에서 제거할까요?\n\n${familyStatus} ${consequence}`)
            || !actions.isCurrent()) return;
        }

        try {
          await actions.deletePet();
        } catch (cause) {
          if (!actions.isCurrent()) return;
          const error = petRemovalError(cause);
          if (error.status === "missing") closeLostPet(actions);
          actions.setFailure(error);
          return;
        }
        if (!actions.isCurrent()) return;
        // 204면 목록 확인 전에 대상 접근·선택을 정리하고 그 카드를 뺀다 (#708-R2).
        // 목록 확인을 기다리는 동안 탭 복귀 재조회가 이 화면을 내리지 않게 먼저 붙잡아 둔다 (#708-S7, #870-S2)
        closeLostPet(actions);
        await moveAfterRemoval(actions);
      });
    },

    // 제거한 뒤 목록 확인에 실패했을 때 목록만 다시 읽는다 (#708-S7)
    recheckList(actions: RemovalActions) {
      return run(actions, () => moveAfterRemoval(actions));
    },

    checkLatest(actions: RemovalActions) {
      return run(actions, async () => {
        try {
          await actions.getManagedPet();
        } catch (cause) {
          if (!actions.isCurrent()) return;
          const error = petRemovalError(cause);
          if (error.status === "missing") closeLostPet(actions);
          if (error.status === "forbidden") {
            try {
              await actions.getAccessiblePet();
            } catch (readError) {
              const accessError = petRemovalError(readError);
              if (actions.isCurrent() && (accessError.status === "missing" || accessError.status === "forbidden")) {
                closeLostPet(actions);
              }
            }
          }
          if (actions.isCurrent()) actions.setFailure(error);
          return;
        }
        if (actions.isCurrent()) actions.onReload();
      });
    },
  };
}
