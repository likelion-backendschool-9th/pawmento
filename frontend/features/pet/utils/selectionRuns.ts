/** 공통 선택의 확인(진입·탭 복귀·같은 주소 재확인)은 나중에 시작한 확인이 앞의 확인을 대체한다.
 * 가장 늦게 시작한 확인의 Promise가 끝나야 공통 선택이 정해진다. 상태만 보면 복원 중간의 unselected(기억한 아이를 잃고
 * 남은 목록을 다시 읽기 전)와 끝난 unselected(한 마리 자동 연결이 실패함)를 가릴 수 없어 Promise로 기다린다 (#870-S2, #887 리뷰) */
export function createSelectionRuns() {
  let latest: Promise<unknown> = Promise.resolve();
  // 새 확인이 시작되면 풀린다. 기다리던 확인이 대체되면 그 응답을 기다리지 않고 새 확인으로 옮긴다 (#887 재리뷰)
  let replaced = signal();
  // 가장 늦게 시작한 확인이 끝났는지. 대체된 진입 확인이 이전 응답을 기다리느라 pending으로 남아도, 이 값으로 끝난 것으로 본다
  let idle = true;
  const listeners = new Set<() => void>();

  function setIdle(next: boolean) {
    if (idle === next) return;
    idle = next;
    listeners.forEach((fn) => fn());
  }

  return {
    track<T>(run: Promise<T>) {
      latest = run;
      setIdle(false);
      const previous = replaced;
      replaced = signal();
      previous.fire();
      const finish = () => { if (latest === run) setIdle(true); };
      run.then(finish, finish);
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
    isIdle: () => idle,
    subscribe(fn: () => void) {
      listeners.add(fn);
      return () => { listeners.delete(fn); };
    },
  };
}

type EntryCheck = { key: string | null; pending: boolean };

/** 지금 주소의 진입 확인이 끝나지 않았는지. 주소가 바뀐 첫 렌더링(진입 확인 시작 전)은 확인 중이다(#694 리뷰).
 * 같은 주소에서 뒤에 시작한 확인(탭 복귀)이 진입 확인을 대체해 먼저 끝나면, 대체된 진입 확인이 이전 응답을 기다리느라
 * pending으로 남아 있어도 끝난 것으로 본다. 그렇지 않으면 이전 응답이 올 때까지 확인 중 화면이 남는다 (#870-S2, #887 재리뷰) */
export function entryCheckPending(entry: EntryCheck, key: string, latestSettled: boolean) {
  return entry.key !== key || (entry.pending && !latestSettled);
}

function signal() {
  let fire = () => {};
  const promise = new Promise<void>((resolve) => { fire = resolve; });
  return { promise, fire };
}
