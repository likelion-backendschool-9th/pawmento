import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { recheckSelectionAfterRemoval } from "../../pet/utils/petManagementRemoval.ts";
import type { ServerPet } from "../../pet/types/ServerPet.ts";
import { messageOf } from "../../shell/utils/presentation.ts";

type LeaveActions = {
  isCurrent: () => boolean;
  leave: () => Promise<void>;
  closeDialog: () => void;
  expire: () => void;
  showError: (message: string) => void;
  onAccessLost: (removed: boolean) => Promise<void>;
};

export async function leaveFamilyPet(confirmed: boolean, actions: LeaveActions) {
  if (!actions.isCurrent()) return;
  if (!confirmed) {
    actions.closeDialog();
    return;
  }

  let removed = true;
  try {
    await actions.leave();
  } catch (cause) {
    if (!actions.isCurrent()) return;
    const code = cause instanceof ApplicationError ? cause.code : undefined;
    if (code === "UNAUTHORIZED") {
      actions.expire();
      return;
    }
    if (code !== "FORBIDDEN" && code !== "NOT_FOUND") {
      actions.showError(messageOf(cause));
      return;
    }
    removed = false;
  }
  if (actions.isCurrent()) await actions.onAccessLost(removed);
}

export async function reloadAfterFamilyLeave(
  selection: Parameters<typeof recheckSelectionAfterRemoval>[0],
  petId: string,
  isCurrent: () => boolean,
  list: () => Promise<ServerPet[]>,
) {
  const [result, pets] = await Promise.allSettled([
    recheckSelectionAfterRemoval(selection, petId, isCurrent),
    list(),
  ]);
  if (result.status === "rejected" || result.value === "failed" || pets.status === "rejected") return null;
  return pets.value.filter((pet) => pet.id !== petId);
}
