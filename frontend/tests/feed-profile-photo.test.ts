import assert from "node:assert/strict";
import test from "node:test";
import {
  cancelUnusedProfilePhotos,
  profilePhotoIds,
  uploadProfilePhoto,
  type ProfileMediaApi,
} from "../features/mypage/hooks/uploadProfilePhoto.ts";

type Status = "PENDING" | "UPLOADING" | "PROCESSING" | "READY" | "REJECTED";

// 업로드 시작 → 파일 전송 → 상태 조회를 흉내 낸다. cancel로 정리를 요청한 사진 id를 남긴다
function fakeMedia(afterUpload: Status, polled: Status = afterUpload) {
  const cancelled: string[] = [];
  const asset = (status: Status) => ({ assetId: "31", petId: null, purpose: "MEMBER_PROFILE", type: "IMAGE", status });
  const api = {
    async create() { return asset("PENDING"); },
    async upload() { return asset(afterUpload); },
    async get() { return asset(polled); },
    async cancel(_pet: string | null, assetId: string) { cancelled.push(assetId); },
  } as unknown as ProfileMediaApi;
  return { api, cancelled };
}

const file = () => new File([new Uint8Array([1])], "me.png", { type: "image/png" });
const prepare = async (selected: File) => selected;

// 대기할 때마다 시계를 그만큼 앞으로 돌린다
function clock() {
  let time = 0;
  return { now: () => time, sleep: async (ms: number) => { time += ms; } };
}

test("#1096-S4 검사가 끝나면 사진 id를 돌려주고 정리를 요청하지 않는다", async () => {
  const { api, cancelled } = fakeMedia("PROCESSING", "READY");
  assert.equal(await uploadProfilePhoto(api, file(), { prepare, ...clock() }), "31");
  assert.deepEqual(cancelled, []);
});

test("#1096-S4 검사가 120초 안에 끝나지 않으면 실패하고 올린 사진의 정리를 요청한다", async () => {
  const { api, cancelled } = fakeMedia("PROCESSING");
  await assert.rejects(uploadProfilePhoto(api, file(), { prepare, ...clock() }), /사진을 올리지 못했어요/);
  assert.deepEqual(cancelled, ["31"]);
});

test("#1096-S4 검사에서 거절되면 실패하고 올린 사진의 정리를 요청한다", async () => {
  const { api, cancelled } = fakeMedia("PROCESSING", "REJECTED");
  await assert.rejects(uploadProfilePhoto(api, file(), { prepare, ...clock() }), /사진을 올리지 못했어요/);
  assert.deepEqual(cancelled, ["31"]);
});

test("#1096-S4 커버 사진을 올리다 실패해 다시 저장하면 이미 올린 프로필 사진은 다시 올리지 않는다", async () => {
  const avatar = file();
  const cover = file();
  const uploaded = new Map<File, string>();
  const sent: File[] = [];
  let coverFails = true;
  const upload = async (selected: File) => {
    sent.push(selected);
    if (selected === cover && coverFails) throw Error("전송 실패");
    return selected === avatar ? "41" : "42";
  };
  const draft = { avatarFile: avatar, coverFile: cover, avatarAssetId: "11", coverAssetId: "12" };

  await assert.rejects(profilePhotoIds(draft, uploaded, upload), /전송 실패/);
  coverFails = false;
  assert.deepEqual(await profilePhotoIds(draft, uploaded, upload), { avatarAssetId: "41", coverAssetId: "42" });
  assert.deepEqual(sent, [avatar, cover, cover], "프로필 사진은 한 번만 올린다");

  // 바꾸지 않은 사진은 지금 id를 그대로 쓰고 아무것도 올리지 않는다
  assert.deepEqual(await profilePhotoIds({ avatarAssetId: "11", coverAssetId: null }, new Map(), upload), {
    avatarAssetId: "11", coverAssetId: null,
  });
  assert.equal(sent.length, 3);
});

test("#1096-S4 저장한 사진은 남기고, 올렸지만 쓰지 않은 사진만 정리를 요청한다", () => {
  const { api, cancelled } = fakeMedia("READY");
  const uploaded = new Map<File, string>([[file(), "41"], [file(), "43"]]);
  cancelUnusedProfilePhotos(api, uploaded, ["41", null]);
  assert.deepEqual(cancelled, ["43"]);
  assert.equal(uploaded.size, 0);

  // 편집을 닫으면 올린 사진을 모두 정리한다
  const closing = new Map<File, string>([[file(), "44"]]);
  cancelUnusedProfilePhotos(api, closing);
  assert.deepEqual(cancelled, ["43", "44"]);
});
