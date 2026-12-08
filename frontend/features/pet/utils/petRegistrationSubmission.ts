import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { SessionSource } from "../../member/types/account.ts";
import { messageOf } from "../../shell/utils/presentation.ts";
import type { ManagedPet, RegisterPetInput } from "../types/ManagedPet.ts";
import type { ServerPetState } from "../types/ServerPet.ts";

type RegistrationSession = { source: SessionSource; accountId: string | null };

export type RegistrationState =
  | { status: "idle"; message?: string }
  | { status: "saving" | "saved" }
  | { status: "unconfirmed" | "login-required"; message: string };

export async function registerPetWithPreparedPhoto(
  cache: { current: number | undefined },
  prepare: () => Promise<number | undefined>,
  register: (assetId: number) => Promise<ManagedPet>,
): Promise<ManagedPet> {
  const assetId = cache.current ?? await prepare();
  if (assetId === undefined) throw new Error("사진 요청이 취소됐어요.");
  cache.current = assetId;

  try {
    return await register(assetId);
  } catch (cause) {
    if (cause instanceof ApplicationError && (cause.code === "NOT_FOUND" || cause.code === "CONFLICT")) {
      cache.current = undefined;
    }
    throw cause;
  }
}

export function createPetRegistrationSubmission(getSession: () => RegistrationSession | null) {
  let status: RegistrationState["status"] = "idle";

  return async (
    input: RegisterPetInput,
    register: (input: RegisterPetInput) => Promise<ManagedPet>,
    publish: (state: RegistrationState) => void,
    onSaved: (pet: ManagedPet) => void,
  ) => {
    const started = getSession();
    const canSubmit = status === "idle" || status === "unconfirmed";
    if (!canSubmit || started?.source !== "http" || !started.accountId) return;
    const accountId = started.accountId;

    function isCurrent() {
      const session = getSession();
      return session?.source === "http" && session.accountId === accountId;
    }

    function update(state: RegistrationState) {
      status = state.status;
      publish(state);
    }

    update({ status: "saving" });
    let pet: ManagedPet;
    try {
      pet = await register(input);
    } catch (cause) {
      if (!isCurrent()) return;
      const code = cause instanceof ApplicationError ? cause.code : undefined;
      const message = messageOf(cause);
      if (code === "PET_REGISTRATION_UNCONFIRMED") update({ status: "unconfirmed", message });
      else if (code === "UNAUTHORIZED") update({ status: "login-required", message });
      else update({ status: "idle", message });
      return;
    }

    if (!isCurrent()) return;
    update({ status: "saved" });
    onSaved(pet);
  };
}

/** 등록 화면의 흐름(#888-S6). pending: 진입 확인 중이라 아직 정하지 않는다, mode: 첫 등록이라 시작 공간을 고른다,
 * direct: 함께하는 아이가 한 마리 이상 확인돼 지금처럼 바로 등록한다. 화면은 pending이 아닌 첫 값으로 한 번 정한다 */
export type RegistrationFlow = "pending" | "mode" | "direct";

export function registrationFlow(state: Pick<ServerPetState, "status" | "requestedId">, entryPending: boolean): RegistrationFlow {
  if (entryPending || state.status === "loading") return "pending";
  if (state.status === "ready") return "direct";
  if (state.status === "unselected" && state.requestedId === null) return "direct";
  // empty와, 마리 수를 확인하지 못한 상태(error·forbidden·missing 등)는 시작 공간을 고르게 한다
  return "mode";
}
