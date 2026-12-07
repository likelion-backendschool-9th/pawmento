import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import { messageOf } from "../../shell/utils/presentation.ts";
import type { ManagedPet } from "../types/ManagedPet.ts";

const modeParam = "mode";
const changeMode = "change";
const directMode = "direct";

export function legacyPetModeId(pathname: string) {
  return /^\/pets\/([1-9]\d*)\/settings\/mode\/?$/.exec(pathname)?.[1];
}

export function petManagementModeHref(petId: string, entrance: "change" | "direct" = changeMode) {
  return `/pets/manage/${encodeURIComponent(petId)}?${modeParam}=${entrance}`;
}

export function modeEntry(searchParams: Pick<URLSearchParams, "get">, petId: string) {
  if (searchParams.get(modeParam) === directMode) {
    return {
      viewOnLoad: "mode",
      backLabel: "프로필로 돌아가기",
      returnHref: `/pets/manage/${encodeURIComponent(petId)}`,
    } as const;
  }
  // 목록에서 연 모드 화면은 위의 ‘← 함께하는 친구들’이 곧 목록 복귀라 복귀 버튼을 따로 두지 않는다 (#856)
  if (searchParams.get(modeParam) === changeMode) {
    return {
      viewOnLoad: "mode",
      backLabel: null,
      returnHref: "/pets",
    } as const;
  }
  return {
    viewOnLoad: "profile",
    backLabel: "프로필로 돌아가기",
    returnHref: null,
  } as const;
}

type SaveMode = (petId: string, mode: ManagedPet["mode"]) => Promise<void>;

type ModeResult =
  | { status: "saved" }
  | { status: "login-required" }
  | { status: "error"; message: string };

export function createModeSubmission(isActive: () => boolean, save: SaveMode) {
  let pending = false;

  return async (pet: Pick<ManagedPet, "id" | "mode">, selected: ManagedPet["mode"]): Promise<ModeResult | undefined> => {
    if (pending || !isActive() || selected === pet.mode) return;
    pending = true;

    try {
      await save(pet.id, selected);
      return isActive() ? { status: "saved" } : undefined;
    } catch (cause) {
      if (!isActive()) return;
      if (cause instanceof ApplicationError && cause.code === "UNAUTHORIZED") {
        return { status: "login-required" };
      }
      return { status: "error", message: messageOf(cause) };
    } finally {
      pending = false;
    }
  };
}
