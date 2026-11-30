import test from "node:test";
import assert from "node:assert/strict";
import {
  SHEET_PREFERENCE_KEY,
  firstSheetSize,
  preferenceAfterChange,
  preferenceInEffect,
  readSheetPreference,
  reopenButtonLabel,
  sheetSizeAfterFix,
  toggledSheetSize,
  writeSheetPreference,
  type PreferenceStorage,
} from "../features/map/utils/sheetState.ts";
import { sheetCount, type SheetView } from "../features/map/utils/nearbyView.ts";

test("#317-S3 이 화면에 기준점이 없으면 기억과 상관없이 시트 없이 지도만 보인다", () => {
  assert.equal(firstSheetSize(false, null), "hidden");
  assert.equal(firstSheetSize(false, "shown"), "hidden");
  assert.equal(firstSheetSize(false, "hidden"), "hidden");
});

test("#317-S4 기준점이 생기면 숨김 기억이 아닐 때 작은 시트를 열고, 숨김 기억이면 버튼만 보인다", () => {
  assert.equal(firstSheetSize(true, null), "small");
  assert.equal(firstSheetSize(true, "shown"), "small");
  assert.equal(firstSheetSize(true, "hidden"), "hidden");
});

test("#317-S4 위치를 읽어도 이미 열려 있는 시트의 크기는 그대로다(처음이든 다시든, 영역 시트를 절반으로 펼쳐 둔 채 처음 읽어도)", () => {
  assert.equal(sheetSizeAfterFix({ size: "half", hadReference: false, preference: null }), "half");
  assert.equal(sheetSizeAfterFix({ size: "small", hadReference: false, preference: "hidden" }), "small");
  assert.equal(sheetSizeAfterFix({ size: "half", hadReference: true, preference: "shown" }), "half");
});

test("#317-S4 숨겨 둔 채로 위치를 읽으면, 기준점이 이미 있었으면 숨김을 유지하고 처음이면 기억을 따른다", () => {
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: true, preference: null }), "hidden");
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: true, preference: "shown" }), "hidden");
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: false, preference: "hidden" }), "hidden");
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: false, preference: "shown" }), "small");
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: false, preference: null }), "small");
});

test("#317-S5 머리를 누르면 작게 → 절반 → 전체 → 작게로 바뀌고, 숨김은 그대로다", () => {
  assert.equal(toggledSheetSize("small"), "half");
  assert.equal(toggledSheetSize("half"), "full");
  assert.equal(toggledSheetSize("full"), "small");
  assert.equal(toggledSheetSize("hidden"), "hidden");
});

test("#317-S6 숨기면 숨김, 다시 열면 보임으로 기억하고, 크기만 바꾼 것은 기억하지 않는다", () => {
  assert.equal(preferenceAfterChange("hidden", "small"), "hidden");
  assert.equal(preferenceAfterChange("hidden", "half"), "hidden");
  assert.equal(preferenceAfterChange("small", "hidden"), "shown");
  assert.equal(preferenceAfterChange("half", "small"), undefined);
  assert.equal(preferenceAfterChange("small", "half"), undefined);
  assert.equal(preferenceAfterChange("hidden", "hidden"), undefined);
});

test("#317-S6 숨은 시트를 다시 여는 버튼의 글자", () => {
  // 시트를 연 적이 없고 내 위치도 없으면(처음) 개수를 알아도 "보기"다
  assert.equal(reopenButtonLabel(false, false, null), "이 지역 장소 보기");
  assert.equal(reopenButtonLabel(false, false, 4), "이 지역 장소 보기");
  // 숨김 기억 때문에 시트를 열지 않았어도 내 위치가 있으면 개수를 붙인다(#317-S4)
  assert.equal(reopenButtonLabel(false, true, 7), "이 지역 장소 7곳");
  // 연 뒤 숨기면 개수를 붙인다. 개수를 모르면(불러오는 중·오류) 붙이지 않는다
  assert.equal(reopenButtonLabel(true, false, 5), "이 지역 장소 5곳");
  assert.equal(reopenButtonLabel(true, false, 0), "이 지역 장소 0곳");
  assert.equal(reopenButtonLabel(true, true, null), "이 지역 장소 보기");
  // 서버가 조회를 잘랐으면 "이상"을 붙인다
  assert.equal(reopenButtonLabel(true, true, 500, true), "이 지역 장소 500곳 이상");
});

test("#317-S6 기억은 보임·숨김 한 값뿐이고, 저장소를 쓸 수 없어도 정상으로 동작한다", () => {
  const data = new Map<string, string>();
  const storage: PreferenceStorage = {
    getItem: (key) => data.get(key) ?? null,
    setItem: (key, value) => void data.set(key, value),
  };
  assert.equal(readSheetPreference(storage), null);
  writeSheetPreference(storage, "hidden");
  assert.equal(data.get(SHEET_PREFERENCE_KEY), "hidden");
  assert.equal(readSheetPreference(storage), "hidden");
  writeSheetPreference(storage, "shown");
  assert.equal(readSheetPreference(storage), "shown");
  // 알 수 없는 값은 기억이 없는 것으로 본다
  data.set(SHEET_PREFERENCE_KEY, "half");
  assert.equal(readSheetPreference(storage), null);
  // 저장소가 없거나 읽기·쓰기가 실패해도 던지지 않는다
  const broken: PreferenceStorage = {
    getItem: () => {
      throw new Error("blocked");
    },
    setItem: () => {
      throw new Error("blocked");
    },
  };
  assert.equal(readSheetPreference(broken), null);
  assert.doesNotThrow(() => writeSheetPreference(broken, "hidden"));
  assert.equal(readSheetPreference(null), null);
  assert.doesNotThrow(() => writeSheetPreference(null, "hidden"));
});

test("#317-S6 숨은 시트의 버튼에 붙는 개수는 목록 줄 수이고, 비었으면 0, 불러오는 중이거나 오류면 모른다", () => {
  const view = (body: SheetView["body"]): SheetView => ({ title: "", summary: "", body });
  const row = { place: {} as never, distance: "" };
  assert.equal(sheetCount(view({ kind: "rows", rows: [row, row, row], note: null })), 3);
  assert.equal(sheetCount(view({ kind: "none", text: "", note: null })), 0);
  assert.equal(sheetCount(view({ kind: "loading" })), null);
  assert.equal(sheetCount(view({ kind: "error", message: "" })), null);
  assert.equal(sheetCount(view({ kind: "nothingChosen", text: "" })), null);
});

test("#317-S4 저장소에 쓰지 못해도 이 화면에서 직접 숨긴 시트는 첫 위치를 읽은 뒤에도 숨은 채다", () => {
  // "이 지역 장소 보기" → ✕ → "내 위치". 쓰기가 실패해 저장된 값은 없고, 이 화면의 선택(숨김)만 남아 있다
  const broken: PreferenceStorage = {
    getItem: () => null,
    setItem: () => {
      throw new Error("blocked");
    },
  };
  assert.doesNotThrow(() => writeSheetPreference(broken, "hidden"));
  const preference = preferenceInEffect("hidden", readSheetPreference(broken));
  assert.equal(preference, "hidden");
  assert.equal(sheetSizeAfterFix({ size: "hidden", hadReference: false, preference }), "hidden");
  // 이 화면에서 정한 것이 없으면 저장된 값을 따른다. 이 화면에서 다시 열었으면 그 선택이 이긴다
  assert.equal(preferenceInEffect(null, "hidden"), "hidden");
  assert.equal(preferenceInEffect(null, null), null);
  assert.equal(preferenceInEffect("shown", "hidden"), "shown");
});
