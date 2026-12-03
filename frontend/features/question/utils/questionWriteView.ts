import type { ServerAnswer } from "../types/QuestionRead.ts";
import type { ServerPet } from "../../pet/types/ServerPet.ts";
export function questionWriteRoute(path: string) {
  const match = /^\/pets\/([1-9]\d*)\/questions(?:\/(answers)\/(new|[1-9]\d*)(\/edit)?)?$/.exec(path);
  if (!match) return null;
  if (!match[2]) return { kind: "current" as const, petId: match[1] };
  if (match[3] === "new" && !match[4]) return { kind: "new" as const, petId: match[1] };
  if (match[3] !== "new" && match[4]) return { kind: "edit" as const, petId: match[1], answerId: match[3] };
  return null;
}
export function questionActions(memberId: string, pet: Pick<ServerPet, "id" | "mode" | "accessRole">, answer: ServerAnswer) {
  const current = answer.petId === pet.id && answer.mode === pet.mode;
  const mine = answer.author.memberId === memberId;
  return { edit: current && mine, delete: current && (mine || pet.accessRole === "OWNER") };
}

export function writeMessage(failure: string) {
  return failure === "unknown" ? "저장 결과를 확인하지 못했어요. 중복으로 보내지 않고 저장된 답변을 확인해 주세요."
    : failure === "conflict" ? "답변이나 질문 상태가 달라졌어요. 작성 중인 내용은 유지했어요. 최신 상태를 확인해 주세요."
    : failure === "forbidden" ? "답변을 변경할 권한을 다시 확인해 주세요."
    : failure === "missing" ? "질문이나 답변을 찾을 수 없어요."
    : failure === "invalid" ? "답변 내용을 확인해 주세요." : "로그인이 필요해요.";
}
