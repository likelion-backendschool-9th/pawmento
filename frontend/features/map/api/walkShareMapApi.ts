import { parseShareMapFrame, SHARE_MAP_TIMEOUT_MS, type ShareMap } from "../utils/walkShareMap.ts";

type Fetch = (input: string, init?: RequestInit) => Promise<Response>;

// 공유 카드의 지도 바탕을 받는다(#979-R5). 이미지와 응답 헤더(중심·확대 단계)가 함께 필요해 JSON 클라이언트 대신 fetch를 쓴다.
// 지도를 받지 못하면(204, 오류, 시간 초과) null이다. 공유는 지도 없이 이어 간다(#979-S13)
// 큰 지도(424×280@2)는 size=large로 따로 요청한다. 크기를 묻지 않는 이전 화면은 서버가 이전 크기로 준다(#1007-S21)
export async function loadShareMap(walkId: string, fetcher: Fetch = fetch, timeoutMs = SHARE_MAP_TIMEOUT_MS): Promise<ShareMap | null> {
  if (!/^[1-9]\d*$/.test(walkId)) return null;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetcher(`/api/v1/maps/walks/${walkId}/share-map?size=large`, {
      credentials: "include", signal: controller.signal, cache: "no-store",
    });
    if (response.status !== 200) return null;
    const frame = parseShareMapFrame(response.headers);
    if (!frame) return null;
    const image = await response.blob();
    return image.size > 0 ? { image, frame } : null;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}
