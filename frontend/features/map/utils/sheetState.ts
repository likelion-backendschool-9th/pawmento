// 주변 목록 시트가 열려 있는지, 얼마나 크게 열려 있는지를 정하는 규칙(#317-S3~S6). 화면 없이 테스트한다.
// 숨김·작게·절반·전체다. 끌어서 크기를 바꾸는 것은 다음 단계에서 더하고, 지금은 머리를 눌러 작게 → 절반 → 전체 → 작게로 바꾼다.

export type SheetSize = "hidden" | "small" | "half" | "full";

// 이 기기에 기억하는 "보임·숨김". 한 번도 정하지 않았으면 null이다. 위치나 목록은 기억하지 않는다.
export type SheetPreference = "shown" | "hidden" | null;

// 화면을 처음 열었을 때의 크기(#317-S3). 이 화면에 목록의 기준점이 없으면 기억과 상관없이 숨김이다(시트 없이 지도만 보인다).
export function firstSheetSize(hasReference: boolean, preference: SheetPreference): SheetSize {
  if (!hasReference) return "hidden";
  return preference === "hidden" ? "hidden" : "small";
}

// "내 위치"로 위치를 읽었을 때의 크기(#317-S4). "내 위치"는 목록을 여닫는 버튼이 아니다.
// - 시트가 열려 있으면(작게·절반) 크기를 그대로 둔다. 영역 목록을 펼쳐 둔 채 처음 위치를 읽어도 같다.
// - 숨겨 둔 채로 기준점이 이미 있었으면 그대로 숨긴다.
// - 처음 기준점을 정하는데 숨겨 있으면 기억을 따른다(기억이 숨김이 아니면 작은 시트를 연다).
export function sheetSizeAfterFix(input: {
  size: SheetSize;
  hadReference: boolean;
  preference: SheetPreference;
}): SheetSize {
  if (input.size !== "hidden") return input.size;
  if (input.hadReference) return "hidden";
  return firstSheetSize(true, input.preference);
}

// 지금 적용할 "보임·숨김". 이 화면에서 사용자가 직접 고른 것이 있으면 그것을 먼저 쓴다. 저장소에 쓰지 못해도 이 화면의 선택은 지켜진다(#317-S4).
export function preferenceInEffect(sessionChoice: SheetPreference, stored: SheetPreference): SheetPreference {
  return sessionChoice ?? stored;
}

// 머리를 눌렀을 때 작게 → 절반 → 전체 → 작게(숨김은 이 동작과 상관없다)
export function toggledSheetSize(size: SheetSize): SheetSize {
  if (size === "small") return "half";
  if (size === "half") return "full";
  if (size === "full") return "small";
  return size;
}

// 사용자가 시트를 숨기거나 열었을 때 기억할 값. 크기를 바꾸기만 한 것(작게 ↔ 절반)은 기억하지 않는다(null).
export function preferenceAfterChange(next: SheetSize, previous: SheetSize): SheetPreference | undefined {
  if (next === "hidden" && previous !== "hidden") return "hidden";
  if (next !== "hidden" && previous === "hidden") return "shown";
  return undefined;
}

// 숨은 시트를 다시 여는 버튼의 글자(#317-S3, S4, S6). 시트를 연 적이 있거나 거리의 기준(내 위치)이 있으면 "이 지역 장소 N곳"이다.
// 시트를 한 번도 열지 않았고 기준도 없으면(처음 상태) 개수를 알아도, 개수를 모르면(불러오는 중·오류) "이 지역 장소 보기"다.
export function reopenButtonLabel(opened: boolean, hasReference: boolean, count: number | null, more = false): string {
  if ((!opened && !hasReference) || count === null) return "이 지역 장소 보기";
  return `이 지역 장소 ${count}곳${more ? " 이상" : ""}`;
}

// 저장소(localStorage)에 기억할 때 쓰는 이름과 값. 저장소를 쓸 수 없어도 화면은 정상으로 동작한다.
export const SHEET_PREFERENCE_KEY = "pawmento.map.nearby-sheet";

export type PreferenceStorage = Pick<Storage, "getItem" | "setItem">;

export function readSheetPreference(storage: PreferenceStorage | null): SheetPreference {
  try {
    const value = storage?.getItem(SHEET_PREFERENCE_KEY);
    return value === "shown" || value === "hidden" ? value : null;
  } catch {
    return null;
  }
}

export function writeSheetPreference(storage: PreferenceStorage | null, value: Exclude<SheetPreference, null>): void {
  try {
    storage?.setItem(SHEET_PREFERENCE_KEY, value);
  } catch {
    // 저장하지 못해도 이 화면의 동작은 그대로다
  }
}
