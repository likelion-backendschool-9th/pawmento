import assert from "node:assert/strict";
import test from "node:test";
import { createApiClient } from "../lib/http/apiClient.ts";
import { createWalkApi } from "../features/map/api/walkApi.ts";
import { createWalkSession } from "../features/map/walkSession.ts";

const point = { latitude: 37.5, longitude: 127, recordedAt: "2026-12-05T01:00:15Z" };
const walk = { walkId: 29, startedAt: "2026-12-05T01:00:00Z", endedAt: null, status: "IN_PROGRESS" };

test("#167-S1 서버 경로를 복원하고 같은 산책에 새 좌표만 전송한다", async () => {
  const requests: Array<{ url: string; body: unknown }> = [];
  const api = createWalkApi(createApiClient({ fetch: async (input, options) => {
    requests.push({ url: String(input), body: options?.body ? JSON.parse(String(options.body)) : null });
    return options?.method === "POST"
      ? new Response(null, { status: 204 })
      : Response.json({ ...walk, points: [point] });
  } }));
  const restored = await createWalkSession(api).restore("10", api.current);
  assert(restored);
  assert.equal(restored.walk.walkId, "29");
  assert.deepEqual(restored.recorder.points, [point]);
  assert.equal(restored.recorder.pendingCount, 0);
  const next = { ...point, recordedAt: "2026-12-05T01:00:30Z" };
  restored.recorder.record(next);
  await restored.recorder.flush();
  assert.deepEqual(requests, [
    { url: "/api/v1/maps/walks/current?petId=10", body: null },
    { url: "/api/v1/maps/walks/29/points", body: { points: [next] } },
  ]);
});

test("#167-S3 현재 산책 조회가 204이면 진행 중인 산책이 없다", async () => {
  const api = createWalkApi(createApiClient({ fetch: async () => new Response(null, { status: 204 }) }));
  assert.equal(await createWalkSession(api).restore("10", api.current), null);
});

test("#167-S7 조회 실패를 진행 중인 산책 없음으로 바꾸지 않는다", async () => {
  const api = createWalkApi(createApiClient({ fetch: async () => new Response(null, { status: 503 }) }));
  await assert.rejects(createWalkSession(api).restore("10", api.current), { status: 503 });
});

test("#167-S9 데모 반려동물은 서버 복원을 요청하지 않는다", async () => {
  const api = createWalkApi(createApiClient({ fetch: async () => assert.fail("unexpected HTTP request") }));
  assert.equal(await createWalkSession(api).restore("demo-pet", api.current), null);
});

test("#167-S11 좌표가 없는 진행 중인 산책도 같은 산책 ID와 시작 시각으로 복원한다", async () => {
  const api = createWalkApi(createApiClient({ fetch: async () => Response.json({ ...walk, points: [] }) }));
  const restored = await createWalkSession(api).restore("10", api.current);
  assert(restored);
  assert.equal(restored.walk.startedAt, walk.startedAt);
  assert.equal(restored.walk.walkId, "29");
  assert.deepEqual(restored.recorder.points, []);
});
