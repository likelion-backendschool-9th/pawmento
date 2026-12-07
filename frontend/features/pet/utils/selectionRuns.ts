/** 공통 선택의 확인(진입·탭 복귀·같은 주소 재확인)은 나중에 시작한 확인이 앞의 확인을 대체한다.
 * 가장 늦게 시작한 확인의 Promise가 끝나야 공통 선택이 정해진다. 상태만 보면 복원 중간의 unselected(기억한 아이를 잃고
 * 남은 목록을 다시 읽기 전)와 끝난 unselected(한 마리 자동 연결이 실패함)를 가릴 수 없어 Promise로 기다린다 (#870-S2, #887 리뷰) */
export function createSelectionRuns() {
  let latest: Promise<unknown> = Promise.resolve();
  // 새 확인이 시작되면 풀린다. 기다리던 확인이 대체되면 그 응답을 기다리지 않고 새 확인으로 옮긴다 (#887 재리뷰)
  let replaced = signal();

  return {
    track<T>(run: Promise<T>) {
      latest = run;
      const previous = replaced;
      replaced = signal();
      previous.fire();
      return run;
    },
    // 가장 늦게 시작한 확인이 끝날 때까지 기다린다. 기다리는 동안 새 확인이 시작되면 이전 확인의 응답이 남아 있어도 새 확인을 기다린다
    async settled() {
      for (;;) {
        const current = latest;
        const finished = await Promise.race([
          current.then(() => true, () => true),
          replaced.promise.then(() => false),
        ]);
        if (finished && current === latest) return;
      }
    },
  };
}

function signal() {
  let fire = () => {};
  const promise = new Promise<void>((resolve) => { fire = resolve; });
  return { promise, fire };
}
