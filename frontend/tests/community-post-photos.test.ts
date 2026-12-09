import assert from "node:assert/strict";
import test from "node:test";
import { createPostApi } from "../features/community/api/postApi.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createPhotoList, hasPhotoDeletion } from "../lib/photoInteractions.ts";
import {
  cancelPostPhotoAssets,
  canUndoPostPhotoDeletion,
  clearDeletedPostPhoto,
  editPostPhoto,
  getPostPhotoCancellationIds,
  getPostPhotoDraftCancellationIds,
  getPostPhotoReplacementTarget,
  getPostPhotoSaveState,
  getRepresentativePostPhoto,
  matchesPhoto,
  movePostPhoto,
  movePostPhotoToIndex,
  removePostPhoto,
  selectPostPhotos,
  undoPostPhotoDeletion,
  uploadPostPhoto,
  type ExistingPostPhoto,
  type NewPostPhoto,
  type PostPhotoList,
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

test("#1091-S8 맨 앞으로 옮긴 사진이 대표가 되고 삭제 뒤에는 남은 순서로 저장한다", () => {
  const [p1, p2, p3] = ["p1", "p2", "p3"].map((id) => ready(id));
  const photos = movePostPhotoToIndex([p1, p2, p3], p3, 0);
  assert.deepEqual(photos, [p3, p1, p2]);
  assert.equal(getRepresentativePostPhoto(photos), p3);

  const deletion = editPostPhoto({ photos, deletedPhoto: null }, p3);
  assert.ok(deletion);
  assert.deepEqual(deletion.photos, [p1, p2]);
  assert.equal(getRepresentativePostPhoto(deletion.photos), p1);
  assert.deepEqual(getPostPhotoSaveState(deletion.photos), { canSave: true, attachmentIds: ["p1", "p2"] });
});

const purpose = "COMMUNITY_POST_ATTACHMENT";

function photoRequests(respond: (url: string, init?: RequestInit) => Response | Promise<Response>) {
  const requests: string[] = [];
  const http = createApiClient({ baseUrl: "", fetch: async (input, init) => {
    const url = String(input);
    requests.push(`${init?.method} ${url}`);
    if (init?.method === "DELETE") return new Response(null, { status: 202 });
    return respond(url, init);
  } });
  const api = createMediaUploadApi(http, purpose);
  return { http, api, requests, cancel: (id: string) => api.cancel(null, id) };
}

test("#1091-S12 삭제한 자산은 되돌리기에 쓰고 다음 삭제·저장 성공·화면 이탈 때 정리한다", async () => {
  const response = Promise.withResolvers<Response>();
  let saveBody: unknown;
  const { http, requests, cancel } = photoRequests((url, init) => {
    assert.equal(url, "/posts");
    saveBody = JSON.parse(String(init?.body));
    return response.promise;
  });
  const [n1, n2, e1] = [ready("11"), ready("12"), existing("91")];
  const original = { photos: [e1, n1, n2], deletedPhoto: null };
  const removed = editPostPhoto(original, n1);
  assert.ok(removed);
  cancelPostPhotoAssets(removed.cancellationIds, cancel);
  assert.deepEqual(removed.photos, [e1, n2]);
  assert.equal(requests.length, 0);

  const restored = undoPostPhotoDeletion(removed, () => "새-id");
  assert.ok(restored);
  assert.deepEqual(restored.photos, [e1, n1, n2]);
  assert.equal(restored.photos[1], n1);
  assert.equal(requests.length, 0);

  const removedAgain = editPostPhoto(restored, n1);
  assert.ok(removedAgain);
  cancelPostPhotoAssets(removedAgain.cancellationIds, cancel);
  const lastRemoval = editPostPhoto(removedAgain, n2);
  assert.ok(lastRemoval);
  cancelPostPhotoAssets(lastRemoval.cancellationIds, cancel);
  assert.deepEqual(requests, ["DELETE /media/11"]);
  assert.equal(undoPostPhotoDeletion(lastRemoval, () => "새-id")?.restored, n2);
  assert.deepEqual(lastRemoval.photos, [e1]);

  const state = getPostPhotoSaveState(lastRemoval.photos);
  assert.ok(state.canSave);
  const save = createPostApi(http).create({ category: "LIFE", title: "산책", body: "오늘", attachmentIds: state.attachmentIds });
  assert.deepEqual(saveBody, { category: "LIFE", title: "산책", body: "오늘", attachmentIds: [91] });
  assert.deepEqual(requests, ["DELETE /media/11", "POST /posts"]);
  response.resolve(Response.json({ postId: 7 }, { status: 201 }));
  assert.equal(await save, "7");
  const cleared = clearDeletedPostPhoto(lastRemoval);
  cancelPostPhotoAssets(cleared.cancellationIds, cancel);
  cancelPostPhotoAssets(getPostPhotoDraftCancellationIds({ ...lastRemoval, deletedPhoto: cleared.deletedPhoto }), cancel);
  assert.deepEqual(requests, ["DELETE /media/11", "POST /posts", "DELETE /media/12"]);

  const n3 = ready("13");
  const leaving = editPostPhoto({ photos: [n3], deletedPhoto: null }, n3);
  assert.ok(leaving);
  cancelPostPhotoAssets(leaving.cancellationIds, cancel);
  assert.equal(requests.includes("DELETE /media/13"), false);
  cancelPostPhotoAssets(getPostPhotoDraftCancellationIds(leaving), cancel);
  assert.deepEqual(requests, ["DELETE /media/11", "POST /posts", "DELETE /media/12", "DELETE /media/13"]);
});

test("#1091-S12 교체는 같은 자리에 넣고 빠진 새 사진만 즉시 취소한다", () => {
  const { requests, cancel } = photoRequests(() => { throw Error("예상하지 않은 요청"); });
  const [e1, n4, other] = [existing("91"), ready("14"), existing("92")];
  const firstReplacement = ready("15");
  const changed = editPostPhoto({ photos: [other, e1, n4], deletedPhoto: null }, e1, firstReplacement);
  assert.ok(changed);
  cancelPostPhotoAssets(changed.cancellationIds, cancel);
  assert.deepEqual(requests, []);
  assert.deepEqual(changed.photos, [other, firstReplacement, n4]);
  assert.deepEqual(getPostPhotoSaveState(changed.photos), { canSave: true, attachmentIds: ["92", "15", "14"] });

  const secondReplacement = ready("16");
  const replaced = editPostPhoto(changed, n4, secondReplacement);
  assert.ok(replaced);
  cancelPostPhotoAssets(replaced.cancellationIds, cancel);
  assert.deepEqual(requests, ["DELETE /media/14"]);
  assert.deepEqual(replaced.photos, [other, firstReplacement, secondReplacement]);
  assert.equal(canUndoPostPhotoDeletion(replaced), false);
  assert.equal(undoPostPhotoDeletion(replaced, () => "새-id"), null);
});

test("#1091-S12 [동시성] 교체 파일을 준비하는 중 대상이 삭제되면 안내하고 새 사진을 적용하지 않는다", async () => {
  const target = existing("91");
  const other = existing("92");
  const list = createPhotoList([target, other]);
  const notice = "교체할 사진이 이미 삭제돼 교체하지 못했어요.";
  assert.deepEqual(getPostPhotoReplacementTarget([other], target), { target: null, notices: [notice] });
  assert.deepEqual(getPostPhotoReplacementTarget(list.photos, target), { target, notices: [] });

  const pendingFile = selected("replacement");
  const preparation = Promise.withResolvers<typeof pendingFile.file>();
  const selection = selectPostPhotos([other], [pendingFile], () => preparation.promise);
  const removed = editPostPhoto(list, target);
  assert.ok(removed);
  preparation.resolve(pendingFile.file);
  const { added } = await selection;

  assert.equal(added[0]?.assetId, null);
  assert.deepEqual(getPostPhotoReplacementTarget(removed.photos, target), { target: null, notices: [notice] });
  assert.deepEqual(removed.photos, [other]);
  assert.equal(undoPostPhotoDeletion(removed, () => "새-id")?.restored, target);
});

test("#1091-S3 [경계] 삭제 기록에 따라 다섯 장을 채웠을 때의 안내를 구분한다", () => {
  const photos = ["1", "2", "3", "4", "5"].map(existing);
  const initial = createPhotoList(photos);
  assert.equal(editPostPhoto(initial, existing("99")), null);
  assert.equal(hasPhotoDeletion(initial), false);

  const removed = editPostPhoto(initial, photos[0]);
  assert.ok(removed);
  assert.equal(hasPhotoDeletion(removed), true);
  assert.equal(canUndoPostPhotoDeletion(removed), true);
  const restored = undoPostPhotoDeletion(removed, () => "새-id");
  assert.ok(restored);
  assert.equal(hasPhotoDeletion(restored), false);

  const fullWithDeletion = { ...removed, photos: [...removed.photos, ready("6")] };
  assert.equal(hasPhotoDeletion(fullWithDeletion), true);
  assert.equal(canUndoPostPhotoDeletion(fullWithDeletion), false);

  const replaced = editPostPhoto(fullWithDeletion, photos[1], ready("7"));
  assert.ok(replaced);
  assert.equal(hasPhotoDeletion(replaced), false);
  const saved = { ...fullWithDeletion, ...clearDeletedPostPhoto(fullWithDeletion) };
  assert.equal(hasPhotoDeletion(saved), false);
  const initialized = { ...fullWithDeletion, ...createPhotoList(photos) };
  assert.equal(hasPhotoDeletion(initialized), false);
  assert.equal(initialized.photos.length, 5);
});

test("#1091-S12 [경계] 다섯 장을 채우면 되돌릴 수 없고 한도가 차도 교체할 수 있다", () => {
  const photos = ["1", "2", "3", "4", "5"].map(existing);
  const removed = editPostPhoto({ photos, deletedPhoto: null }, photos[0]);
  assert.ok(removed);
  assert.equal(canUndoPostPhotoDeletion(removed), true);
  const full = { ...removed, photos: [...removed.photos, ready("6")] };
  assert.equal(canUndoPostPhotoDeletion(full), false);
  assert.equal(undoPostPhotoDeletion(full, () => "새-id"), null);

  const replacement = ready("7");
  const replaced = editPostPhoto(full, photos[1], replacement);
  assert.ok(replaced);
  assert.deepEqual(replaced.photos, [replacement, ...full.photos.slice(1)]);
  assert.equal(replaced.photos.length, 5);
});

test("#1091-S12 [외부] 발급이 실패하면 목록에 남은 사진에만 실패 상태를 표시한다", async () => {
  const file = new File(["jpeg"], "발급.jpg", { type: "image/jpeg" });
  const photo: NewPostPhoto<File> = {
    kind: "new", localId: "취소할-사진", file, status: "prepared", assetId: null, submitted: false,
  };
  for (const removeBeforeFailure of [true, false]) {
    const controller = new AbortController();
    const response = Promise.withResolvers<Response>();
    const { api, cancel, requests } = photoRequests(() => response.promise);
    const updates: NewPostPhoto<File>[] = [];
    let list: PostPhotoList<File> = { photos: [photo], deletedPhoto: null };
    const upload = uploadPostPhoto({
      api, photo, controller, cancel,
      stillListed: () => list.photos.some((item) => matchesPhoto(item, photo)),
      update: (next) => {
        updates.push(next);
        list = { ...list, photos: list.photos.map((item) => matchesPhoto(item, next) ? next : item) };
      },
    });
    if (removeBeforeFailure) {
      const removed = editPostPhoto(list, photo);
      assert.ok(removed);
      list = removed;
      controller.abort();
    }
    response.resolve(new Response(null, { status: 500 }));
    await upload;

    assert.deepEqual(requests, ["POST /media/uploads"]);
    if (removeBeforeFailure) {
      assert.deepEqual(list.photos, []);
      assert.deepEqual(updates.map((update) => update.status), ["uploading"]);
    } else {
      const failed = list.photos[0];
      assert.ok(failed.kind === "new" && failed.status === "failed");
      assert.equal(failed.assetId, null);
      assert.ok(failed.message);
    }
  }
});

test("#1091-S12 [동시성] 발급 중 삭제하고 되돌리면 새 요청을 보내고 늦게 받은 옛 자산만 취소한다", async () => {
  const first = Promise.withResolvers<Response>();
  const second = Promise.withResolvers<Response>();
  const waiting = [first, second];
  const createSignals: (AbortSignal | null | undefined)[] = [];
  const uploadSignals: (AbortSignal | null | undefined)[] = [];
  const file = new File(["jpeg"], "n5.jpg", { type: "image/jpeg" });
  const asset = (assetId: string, status: "PENDING" | "READY") => ({
    assetId, status, petId: null, purpose, type: "IMAGE", expiresAt: "2030-01-01T00:00:00Z",
    mimeType: file.type, sizeBytes: file.size,
  });
  const { api, cancel, requests } = photoRequests((url, init) => {
    if (url === "/media/uploads") {
      createSignals.push(init?.signal);
      const request = waiting.shift();
      assert.ok(request);
      assert.equal(JSON.parse(String(init?.body)).filename, "n5.jpg");
      return request.promise;
    }
    assert.equal(url, "/media/22/content");
    uploadSignals.push(init?.signal);
    return Response.json(asset("22", "READY"));
  });
  const n5: NewPostPhoto<File> = { kind: "new", localId: "n5", file, status: "prepared", assetId: null, submitted: false };
  let list: PostPhotoList<File> = { photos: [n5], deletedPhoto: null };
  function upload(photo: NewPostPhoto<File>, controller: AbortController) {
    return uploadPostPhoto({
      api, photo, controller, cancel,
      stillListed: () => list.photos.some((item) => matchesPhoto(item, photo)),
      update: (next) => { list = { ...list, photos: list.photos.map((item) => matchesPhoto(item, next) ? next : item) }; },
    });
  }

  const controller = new AbortController();
  const firstUpload = upload(n5, controller);
  const removed = editPostPhoto(list, n5);
  assert.ok(removed);
  list = removed;
  controller.abort();
  cancelPostPhotoAssets(removed.cancellationIds, cancel);
  assert.deepEqual(list.photos, []);

  const restored = undoPostPhotoDeletion(list, () => "n5-다시");
  assert.ok(restored?.restored.kind === "new");
  list = restored;
  assert.equal(list.photos[0], restored.restored);
  assert.equal(restored.restored.file, file);
  assert.notEqual(restored.restored.localId, n5.localId);
  const restoredController = new AbortController();
  const secondUpload = upload(restored.restored, restoredController);
  assert.deepEqual(requests, ["POST /media/uploads", "POST /media/uploads"]);
  assert.deepEqual(createSignals, [undefined, undefined]);

  first.resolve(Response.json(asset("21", "PENDING"), { status: 201 }));
  await firstUpload;
  assert.deepEqual(requests, ["POST /media/uploads", "POST /media/uploads", "DELETE /media/21"]);
  assert.equal(list.photos[0].assetId, null);
  second.resolve(Response.json(asset("22", "PENDING"), { status: 201 }));
  await secondUpload;
  assert.deepEqual(requests.filter((request) => request.startsWith("DELETE ")), ["DELETE /media/21"]);
  assert.deepEqual(requests.filter((request) => request.endsWith("/content")), ["POST /media/22/content"]);
  assert.deepEqual(uploadSignals, [restoredController.signal]);
  assert.deepEqual(list.photos, [{ ...restored.restored, status: "ready", assetId: "22" }]);
  assert.deepEqual(getPostPhotoSaveState(list.photos), { canSave: true, attachmentIds: ["22"] });
});
