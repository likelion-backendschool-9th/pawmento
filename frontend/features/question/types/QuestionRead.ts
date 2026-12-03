export type QuestionMode = "ACTIVE" | "GARDEN";
export type CurrentPrompt = { petId: string; mode: QuestionMode; prompt: null | {
  promptId: string; questionId: string; question: string; sequence: number; assignedAt: string;
} };
export type PromptSummary = NonNullable<CurrentPrompt["prompt"]> & {
  petId: string; mode: QuestionMode; completedAt: string | null; answerCount: number;
  myAnswerId: string | null; canAnswer: boolean;
};
export type QuestionFile = {
  assetId: string; type: "IMAGE" | "AUDIO"; available: boolean;
  contentUrl: string | null; thumbnailUrl: string | null;
};
export type ServerAnswer = {
  answerId: string; petId: string; promptId: string; mode: QuestionMode; questionId: string;
  question: string; author: { memberId: string; displayName: string }; content: string;
  answeredAt: string; answeredDate: string; updatedAt: string; version: number; attachments: QuestionFile[];
};
export type QuestionPage<T> = { items: T[]; page: number; size: number; totalElements: number; totalPages: number };
export type PromptDetail = { prompt: PromptSummary; answers: QuestionPage<ServerAnswer> };
