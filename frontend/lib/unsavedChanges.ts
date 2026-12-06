export const unsavedChangesMessage =
  "작성 중인 내용이 있어요. 저장하지 않고 나갈까요?";

/** Each mounted editor owns its registration; disposing one must not clear another.
 * onLeave는 "저장하지 않고 나가기"를 확정했을 때 부른다. 화면 전환이 끝나기 전에 대기 중인 저장을 버리는 데 쓴다(#716 리뷰) */
export function createUnsavedChangesGuard(confirmLeave: () => boolean) {
  const editors = new Map<symbol, (() => void) | undefined>();
  return {
    register(onLeave?: () => void) {
      const editor = Symbol("unsaved editor");
      editors.set(editor, onLeave);
      return () => {
        editors.delete(editor);
      };
    },
    isDirty: () => editors.size > 0,
    confirmNavigation: () => {
      if (editors.size === 0) return true;
      if (!confirmLeave()) return false;
      for (const onLeave of [...editors.values()]) onLeave?.();
      return true;
    },
  };
}
