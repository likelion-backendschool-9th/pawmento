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

const listBack = { label: "함께하는 친구들", href: "/pets" } as const;

// waitingBack은 프로필을 읽는 중·로그인 필요·오류 화면의 복귀 링크다. 조회가 끝난 뒤 복귀 링크가 바뀌지 않게 진입 경로와 같은 곳을 가리킨다
export function modeEntry(searchParams: Pick<URLSearchParams, "get">, petId: string) {
  if (searchParams.get(modeParam) === directMode) {
    const profileHref = `/pets/manage/${encodeURIComponent(petId)}`;
    return {
      viewOnLoad: "mode",
      backLabel: "프로필로 돌아가기",
      returnHref: profileHref,
      waitingBack: { label: "프로필로 돌아가기", href: profileHref },
    } as const;
  }
  // 목록에서 연 모드 화면은 복귀 버튼 하나가 ‘← 함께하는 친구들’이고 목록으로 돌아간다 (#856)
  if (searchParams.get(modeParam) === changeMode) {
    return {
      viewOnLoad: "mode",
      backLabel: listBack.label,
      returnHref: listBack.href,
      waitingBack: listBack,
    } as const;
  }
  // 프로필에는 모드 변경 버튼이 없어(#836) 이 진입에서는 모드 화면을 열지 않는다. 그래서 모드 화면의 복귀 문구도 없다 (#870)
  return {
    viewOnLoad: "profile",
    returnHref: null,
    waitingBack: listBack,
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

// 관리 목록의 첫 탭. 지금 기록 중인 아이의 모드를 먼저 쓰고, 없으면 아이가 있는 첫 모드(일상 → 정원)로 연다 (#844 리뷰)
export function initialPetManagementTab(
  selectedMode: "ACTIVE" | "GARDEN" | null | undefined,
  modes: ReadonlyArray<"ACTIVE" | "GARDEN">,
): "ACTIVE" | "GARDEN" {
  if (selectedMode) return selectedMode;
  if (modes.includes("ACTIVE")) return "ACTIVE";
  return modes.includes("GARDEN") ? "GARDEN" : "ACTIVE";
}
