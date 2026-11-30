import type { Place } from "../types/Place.ts";

// 장소 카드의 가려진 주소 보완(#239). 행정안전부 원본은 주소의 일부를 `*`로 가려서 보낸다.
// 가려진 주소의 장소를 열면 서버가 좌표로 찾은 도로명 주소를 받아 카드에 대신 보인다.

// 주소의 어느 위치든 `*`가 있으면 가려진 주소다(#239-S2). 없거나 비어 있으면 가려진 주소가 아니다.
export function isMaskedAddress(address: string | null): boolean {
  return address !== null && address.includes("*");
}

// 목록·검색 결과에서 보이는 주소. 가려진 주소(`*`)는 그대로 보이지 않고, 알려진 앞부분과 괄호 안의 동만 보인다.
// 예: "서울특별시 강남구 학동로**길 **, *층 (논현동)" → "서울특별시 강남구 학동로 (논현동)". 가려지지 않은 주소는 그대로다.
// 장소 카드도 좌표로 찾은 도로명 주소(#239)를 찾으면 그 주소를 보이고, 찾는 동안과 못 찾았을 때는 이 함수를 쓴다(#317).
export function displayAddress(address: string | null): string | null {
  if (address === null || !isMaskedAddress(address)) return address;
  const suffix = /\s*(\([^()*]*\))\s*$/.exec(address);
  const body = suffix ? address.slice(0, suffix.index) : address;
  const known: string[] = [];
  for (const token of body.split(/\s+/)) {
    const cut = token.indexOf("*");
    if (cut === -1) {
      known.push(token);
      continue;
    }
    // 가려진 조각의 앞부분만 쓰고 그 뒤는 모두 가려진 상세 주소라 버린다
    const front = token.slice(0, cut);
    if (front) known.push(front);
    break;
  }
  const text = known.join(" ").replace(/[\s,]+$/, "");
  const result = suffix ? (text ? `${text} ${suffix[1]}` : suffix[1]) : text;
  return result === "" ? null : result;
}

// 찾은 주소를 장소 id별로 기억한다. 화면은 자기 장소 id의 값만 읽으므로 다른 카드의 늦은 응답이 섞이지 않는다(#239-S10).
// 찾은 주소만 기억하고 실패는 기억하지 않아서, 같은 카드를 다시 열면 다시 시도한다(#239-S3).
// 이 화면에서만 쓰고 브라우저 저장소에는 남기지 않는다(#239-S4).
export class PlaceAddressResolver {
  private readonly found = new Map<string, string>();
  private readonly inFlight = new Set<string>();

  private readonly resolveAddress: (placeId: string) => Promise<string | null>;
  private readonly onChange: () => void;

  // 매개변수 속성(private x)은 node의 타입 제거 방식에서 쓸 수 없어 필드를 직접 적는다
  constructor(
    resolveAddress: (placeId: string) => Promise<string | null>,
    onChange: () => void,
  ) {
    this.resolveAddress = resolveAddress;
    this.onChange = onChange;
  }

  // 카드에 보일 주소. 찾았으면 찾은 주소, 아니면 가려진 글자(*)를 뺀 원래 주소다. 찾는 동안과 못 찾았을 때도 *가 보이지 않는다(#317).
  addressOf(place: Place): string | null {
    return this.found.get(place.id) ?? displayAddress(place.address);
  }

  // 가려진 주소이고 아직 찾지 않았고 찾는 중도 아니면 서버에 묻는다. 실패는 조용히 넘어가 가려진 글자를 뺀 원래 주소가 보인다.
  request(place: Place): void {
    if (!isMaskedAddress(place.address)) return; // #239-S2: 호출을 아낀다
    if (this.found.has(place.id) || this.inFlight.has(place.id)) return; // #239-S4
    this.inFlight.add(place.id);
    this.resolveAddress(place.id)
      .then((address) => {
        if (address === null) return;
        this.found.set(place.id, address);
        this.onChange();
      })
      .catch(() => {
        // 못 찾으면 가려진 글자를 뺀 원래 주소를 보인다(#239-S3, 고침 #317). 오류 문구를 따로 보이지 않는다
      })
      .finally(() => {
        this.inFlight.delete(place.id);
      });
  }
}
