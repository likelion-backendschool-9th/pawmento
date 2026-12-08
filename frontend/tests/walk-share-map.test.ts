import test from "node:test";
import assert from "node:assert/strict";
import { fitsShareMapArea, parseShareMapFrame, projectOnShareMap } from "../features/map/utils/walkShareMap.ts";
import { loadShareMap } from "../features/map/api/walkShareMapApi.ts";

const frame = { latitude: 37.5446, longitude: 127.0375, level: 18, width: 424, height: 280, scale: 2 };

test("#1007-S21 #979-S12 서버가 보낸 중심·확대 단계·크기(424x280@2)를 읽고, 지도 중심은 카드 지도 칸 가운데에 온다", () => {
  const headers = new Headers({ "X-Map-Center": "37.5446,127.0375", "X-Map-Level": "18", "X-Map-Size": "424x280@2" });
  assert.deepEqual(parseShareMapFrame(headers), frame);
  assert.equal(parseShareMapFrame(new Headers({ "X-Map-Level": "18" })), null);

  const center = projectOnShareMap({ latitude: 37.5446, longitude: 127.0375 }, frame);
  assert.ok(Math.abs(center.x - 424) < 1e-6 && Math.abs(center.y - 280) < 1e-6);
});

test("#979-S11 짧은 산책(약 27m)의 양 끝은 최대 확대에서 지도 칸 안에 들어오고 동쪽·북쪽이 각각 오른쪽·위로 그려진다", () => {
  const start = projectOnShareMap({ latitude: 37.5445, longitude: 127.0374 }, frame);
  const end = projectOnShareMap({ latitude: 37.5447, longitude: 127.0376 }, frame);
  for (const point of [start, end]) {
    assert.ok(point.x > 0 && point.x < 848 && point.y > 0 && point.y < 560, JSON.stringify(point));
  }
  assert.ok(end.x > start.x, "동쪽이 오른쪽");
  assert.ok(end.y < start.y, "북쪽이 위");
  // 경로가 점처럼 작지 않다(카드에서 수십 px 이상)
  assert.ok(Math.hypot(end.x - start.x, end.y - start.y) > 40);
});

test("#979-S13 지도가 없거나(204) 실패하거나 시간 안에 오지 않으면 null이고, 산책 id만 담아 같은 서버에 요청한다", async () => {
  const urls: string[] = [];
  const noContent = async (url: string) => { urls.push(url); return new Response(null, { status: 204 }); };
  assert.equal(await loadShareMap("12", noContent), null);
  // 큰 지도를 명시해서 요청한다(#1007-S21)
  assert.deepEqual(urls, ["/api/v1/maps/walks/12/share-map?size=large"]);

  assert.equal(await loadShareMap("12", async () => { throw new TypeError("offline"); }), null);

  const slow = (_url: string, init?: RequestInit) => new Promise<Response>((_, reject) => {
    init?.signal?.addEventListener("abort", () => reject(new DOMException("aborted", "AbortError")));
  });
  assert.equal(await loadShareMap("12", slow, 20), null);

  const ok = async () => new Response(new Blob([new Uint8Array([137, 80, 78, 71])]), {
    status: 200, headers: { "X-Map-Center": "37.5446,127.0375", "X-Map-Level": "18", "X-Map-Size": "424x280@2" },
  });
  const loaded = await loadShareMap("12", ok);
  assert.deepEqual(loaded?.frame, frame);
});

test("#1007-S21 카드 칸과 크기가 다른 지도(이전 서버의 424x167@2)는 지도 바탕으로 쓰지 않는다", () => {
  assert.equal(fitsShareMapArea(frame), true);
  assert.equal(fitsShareMapArea({ ...frame, height: 167 }), false);
  assert.equal(fitsShareMapArea({ ...frame, width: 848, height: 560, scale: 1 }), true);
  // 새 화면 + 이전 서버: 이전 크기 응답은 지도 바탕으로 쓰지 않고 경로만 그린다
  const old = parseShareMapFrame(new Headers({ "X-Map-Center": "37.5446,127.0375", "X-Map-Level": "18", "X-Map-Size": "424x167@2" }));
  assert.ok(old && !fitsShareMapArea(old));
  // 이전 화면 + 새 서버: 서버가 크기를 묻지 않은 요청에 이전 크기를 주므로, 이전 칸(848×334) 가운데에 지도 중심이 온다
  const center = projectOnShareMap({ latitude: old.latitude, longitude: old.longitude }, old);
  assert.ok(Math.abs(center.x - 424) < 1e-6 && Math.abs(center.y - 167) < 1e-6);
});
