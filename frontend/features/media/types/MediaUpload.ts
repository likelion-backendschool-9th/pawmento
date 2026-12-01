export const mediaStatuses = ["PENDING", "UPLOADING", "PROCESSING", "READY", "REJECTED", "DELETING", "DELETED"] as const;
export type MediaUpload = {
  assetId: string; petId: string; purpose: "DIARY_ATTACHMENT"; type: "IMAGE" | "AUDIO";
  status: typeof mediaStatuses[number]; expiresAt: string; failureReason: string | null;
  mimeType: string | null; sizeBytes: number | null; durationMs: number | null;
  previewPath: string | null; thumbnailPath: string | null;
};
