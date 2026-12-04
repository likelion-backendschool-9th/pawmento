import assert from "node:assert/strict";
import test from "node:test";
import {
  getPostPhotoCancellationIds,
  getPostPhotoSaveState,
  movePostPhoto,
  removePostPhoto,
  selectPostPhotos,
  type ExistingPostPhoto,
  type NewPostPhoto,
} from "../features/community/utils/postPhotos.ts";

const MiB = 1024 * 1024;

function selected(localId: string, type = "image/jpeg", size = 1) {
  return { localId, file: { name: localId, type, size } };
}

function existing(assetId: string): ExistingPostPhoto {
  const path = `/api/v1/posts/7/attachments/${assetId}`;
  return { kind: "existing", assetId, contentUrl: `${path}/content`, thumbnailUrl: `${path}/thumbnail` };
}

function ready(assetId: string, submitted = false): NewPostPhoto {
  return { kind: "new", ...selected(`local-${assetId}`), status: "ready", assetId, submitted };
}

function uploading(assetId: string | null): NewPostPhoto {
  return { kind: "new", ...selected(`local-${assetId}`), status: "uploading", assetId, submitted: false };
}

test("#605-S3 기존 사진 두 장에 선택 순서대로 세 장만 추가한다", async () => {
  const original = [existing("11"), existing("12")];
  const choices = [
    selected("1", "image/jpeg", 15 * MiB),
    selected("2", "image/png"),
    selected("3", "image/webp"),
    selected("4"),
  ];
  const result = await selectPostPhotos(original, choices, (file) => ({ ...file, name: `${file.name}-준비` }));

  const photos = [...original, ...result.added];
  assert.equal(photos.length, 5);
  assert.deepEqual(result.added.map(({ localId, status, file }) => [localId, status, file.name]), [
    ["1", "prepared", "1-준비"],
    ["2", "prepared", "2-준비"],
    ["3", "prepared", "3-준비"],
  ]);
  assert.deepEqual(result.notices, ["사진은 5장까지 첨부할 수 있어요"]);
});

test("#605-S3 크기·형식이 맞지 않거나 사진 준비에 실패하면 전송할 목록에 넣지 않는다", async () => {
  const choices = [
    selected("초과", "image/jpeg", 16 * MiB),
    selected("GIF", "image/gif"),
    selected("음성", "audio/mp4"),
    selected("변환", "image/webp", 15 * MiB),
  ];
  const prepared: string[] = [];
  const result = await selectPostPhotos([existing("11")], choices, async (file) => {
    prepared.push(file.name);
    throw Error("처리한 사진이 15MB를 넘거나 형식을 확인할 수 없어요.");
  });

  assert.deepEqual(prepared, ["변환"]);
  assert.deepEqual(result.added, []);
  assert.deepEqual(result.notices, [
    "파일당 최대 15MB까지 추가할 수 있어요.",
    "JPEG·PNG·WebP 사진만 첨부할 수 있어요.",
    "처리한 사진이 15MB를 넘거나 형식을 확인할 수 없어요",
  ]);
});

test("#605-S4 전송 중이거나 실패한 사진이 있으면 저장을 막고 모두 준비되면 화면 순서로 id를 보낸다", () => {
  const photos = [existing("11"), ready("21")];
  const pending = uploading("22");
  assert.deepEqual(getPostPhotoSaveState([...photos, pending]), {
    canSave: false, message: "사진을 올리는 중이에요",
  });
  assert.deepEqual(getPostPhotoSaveState([...photos, ready("22")]), {
    canSave: true, attachmentIds: ["11", "21", "22"],
  });
  const failed = { ...pending, status: "failed", submitted: false, message: "전송 실패" } as const;
  assert.deepEqual(getPostPhotoSaveState([...photos, failed]), {
    canSave: false, message: "올리지 못한 사진을 빼거나 다시 올려 주세요",
  });
});

test("#605-S4 제출한 사진과 기존 사진은 취소 대상에서 빠지고 기존 사진을 빼면 저장 목록에서만 빠진다", () => {
  const original = existing("11");
  const photos = [original, ready("21", true), ready("23")];

  assert.deepEqual(getPostPhotoCancellationIds([...photos, uploading(null)]), ["23"]);
  const remaining = removePostPhoto(photos, original);
  assert.deepEqual(getPostPhotoSaveState(remaining), { canSave: true, attachmentIds: ["21", "23"] });
  assert.deepEqual(getPostPhotoCancellationIds(remaining), ["23"]);
});

test("#605-S5 올리는 중에도 한 칸씩 이동하며 맨 앞과 맨 뒤의 경계를 지킨다", () => {
  const original = existing("11");
  const first = ready("21");
  const pending = uploading("22");
  const photos = Object.freeze([original, first, pending]);

  const moved = movePostPhoto(photos, first, "forward");
  assert.deepEqual(moved.map(({ assetId }) => assetId), ["21", "11", "22"]);
  assert.deepEqual(movePostPhoto(moved, first, "backward"), photos);

  const middle = movePostPhoto(moved, pending, "forward");
  const front = movePostPhoto(middle, pending, "forward");
  const completed = front.map((photo) => photo === pending ? ready("22") : photo);
  assert.deepEqual(getPostPhotoSaveState(completed), { canSave: true, attachmentIds: ["22", "21", "11"] });
  assert.deepEqual(movePostPhoto(front, pending, "forward"), front);
  assert.deepEqual(movePostPhoto(front, original, "backward"), front);
});
