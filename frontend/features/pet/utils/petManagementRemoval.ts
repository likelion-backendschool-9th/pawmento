import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { messageOf } from "../../shell/utils/presentation.ts";

export type PetRemovalError = {
  status: "login-required" | "forbidden" | "missing" | "conflict" | "unconfirmed";
  message: string;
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
  deletePet: () => Promise<void>;
  getManagedPet: () => Promise<unknown>;
  getAccessiblePet: () => Promise<unknown>;
  denyAccess: () => void;
  onRemoved: () => void;
  onReload: () => void;
  setBusy: (value: boolean) => void;
  setPreviewError: (message: string) => void;
  setFailure: (error: PetRemovalError | undefined) => void;
};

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
    remove(petName: string, actions: RemovalActions) {
      return run(actions, async () => {
        actions.setPreviewError("");
        actions.setFailure(undefined);
        let hasFamily: boolean;
        try {
          hasFamily = await actions.hasFamily();
        } catch (cause) {
          if (actions.isCurrent()) actions.setPreviewError(messageOf(cause));
          return;
        }
        if (!actions.isCurrent()) return;

        const familyStatus = hasFamily ? "현재 함께하는 가족이 있어요." : "현재 함께하는 가족이 없어요.";
        const consequence = "가족이 있으면 가장 먼저 가입한 가족이 소유권을 이어받고 기록은 그대로 남아요. "
          + "가족이 없으면 기록이 없는 경우에만 프로필이 삭제돼요.";
        if (!actions.confirm(`${petName} 프로필을 내 관리 목록에서 제거할까요?\n\n${familyStatus} ${consequence}`)
          || !actions.isCurrent()) return;

        try {
          await actions.deletePet();
        } catch (cause) {
          if (!actions.isCurrent()) return;
          const error = petRemovalError(cause);
          if (error.status === "missing") actions.denyAccess();
          actions.setFailure(error);
          return;
        }
        if (!actions.isCurrent()) return;
        actions.denyAccess();
        actions.onRemoved();
      });
    },

    checkLatest(actions: RemovalActions) {
      return run(actions, async () => {
        try {
          await actions.getManagedPet();
        } catch (cause) {
          if (!actions.isCurrent()) return;
          const error = petRemovalError(cause);
          if (error.status === "missing") actions.denyAccess();
          if (error.status === "forbidden") {
            try {
              await actions.getAccessiblePet();
            } catch (readError) {
              const accessError = petRemovalError(readError);
              if (actions.isCurrent() && (accessError.status === "missing" || accessError.status === "forbidden")) {
                actions.denyAccess();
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
