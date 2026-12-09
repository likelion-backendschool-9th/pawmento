export const mediaStatuses = ["PENDING", "UPLOADING", "PROCESSING", "READY", "REJECTED", "DELETING", "DELETED"] as const;
export type AttachmentPurpose = "DIARY_ATTACHMENT" | "QUESTION_ANSWER_ATTACHMENT" | "COMMUNITY_POST_ATTACHMENT" | "MEMBER_PROFILE";
export type ExistingAttachment = { assetId: string; type: "IMAGE" | "AUDIO"; available: boolean; contentUrl: string | null; thumbnailUrl: string | null };
export type MediaUpload = {
  assetId: string; petId: string | null; purpose: AttachmentPurpose; type: "IMAGE" | "AUDIO";
  status: typeof mediaStatuses[number]; expiresAt: string; failureReason: string | null;
  mimeType: string | null; sizeBytes: number | null; durationMs: number | null;
  previewPath: string | null; thumbnailPath: string | null;
};
