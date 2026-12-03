import test from "node:test";
import assert from "node:assert/strict";
import { createApiClient, ApiError } from "../lib/http/apiClient.ts";
import { createMapPinApi, mapPinFailure } from "../features/map/api/mapPinApi.ts";
import { serverMemoryMapRoute } from "../features/map/utils/serverMemoryMapRoute.ts";
const area = { minLatitude: -1, minLongitude: -1, maxLatitude: 1, maxLongitude: 1 };
const pin = { diaryId: 50, latitude: 0, longitude: 0, placeName: "우리 가족의 기억" };

test("#546-S1 서버 핀 조회는 아이·영역·쿠키·중단 신호를 보내고 서버 일기 ID를 보존한다", async () => {
  const requests: { url: string; options?: RequestInit }[] = [];
  const controller = new AbortController();
  const api = createMapPinApi(createApiClient({ fetch: async (url, options) => { requests.push({ url: String(url), options }); return Response.json({ pins: [pin], truncated: true }); } }));
  const result = await api.listPins("1", area, undefined, controller.signal);
  assert.deepEqual(result, { pins: [{ ...pin, diaryId: "50" }], truncated: true, sample: false });
  assert.equal(requests[0].url, "/api/v1/maps/pins?petId=1&minLatitude=-1.000000&minLongitude=-1.000000&maxLatitude=1.000000&maxLongitude=1.000000");
  assert.equal(requests[0].options?.credentials, "include"); assert.equal(requests[0].options?.method, "GET"); assert.equal(requests[0].options?.signal, controller.signal);
  assert.deepEqual(serverMemoryMapRoute("/pets/1/map"), { petId: "1" });
  for (const path of ["/pets/1/map/walk", "/pets/1/map/walks", "/pets/demo/map", "/places"]) assert.equal(serverMemoryMapRoute(path), null, path);
});
test("#546-S2 [보안] 경로로 쓸 수 없는 일기 ID·잘못된 좌표·중복 핀을 거부한다", async () => {
  for (const response of [{ pins: [{ ...pin, diaryId: "../2" }], truncated: false }, { pins: [{ ...pin, diaryId: 9007199254740992 }], truncated: false }, { pins: [{ ...pin, latitude: 91 }], truncated: false }, { pins: [{ ...pin, longitude: null }], truncated: false }, { pins: [pin, pin], truncated: false }, { pins: [pin], truncated: "false" }, { pins: null, truncated: false }]) {
    const api = createMapPinApi(createApiClient({ fetch: async () => Response.json(response) }));
    await assert.rejects(api.listPins("1", area), { code: "INVALID_RESPONSE" });
  }
  const api = createMapPinApi(createApiClient({ fetch: async () => Response.json({ pins: [{ ...pin, diaryId: "9007199254740993", latitude: -1, longitude: -1 }], truncated: false }) }));
  assert.equal((await api.listPins("1", area)).pins[0].diaryId, "9007199254740993");
});
test("#546-S3 [외부] 조회 실패를 예시 핀이나 쓰기·자동 재시도로 대체하지 않는다", async () => {
  const methods: string[] = [];
  const api = createMapPinApi(createApiClient({ fetch: async (_url, options) => { methods.push(options?.method ?? "GET"); return Response.json({ code: "FORBIDDEN" }, { status: 403 }); } }));
  await assert.rejects(api.listPins("1", area), cause => mapPinFailure(cause) === "pet-access-lost");
  assert.deepEqual(methods, ["GET"]);
  for (const [status, expected] of [[401, "session-lost"], [403, "pet-access-lost"], [404, "missing"], [503, "request-failed"]] as const) assert.equal(mapPinFailure(new ApiError(status, "ERROR", "failure")), expected);
});
