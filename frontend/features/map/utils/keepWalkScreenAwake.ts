export function keepWalkScreenAwake(
  document: Pick<Document, "visibilityState" | "addEventListener" | "removeEventListener">,
  wakeLock: Pick<WakeLock, "request"> | undefined,
  onChange: (held: boolean) => void,
) {
  if (!wakeLock) return () => {};
  let sentinel: WakeLockSentinel | undefined;
  let disposed = false;
  let requesting = false;

  const onRelease = () => {
    if (!disposed) onChange(false);
  };
  const sync = () => {
    if (document.visibilityState !== "visible") {
      onChange(false);
      return;
    }
    if (sentinel && !sentinel.released) {
      onChange(true);
      return;
    }
    if (requesting) return;
    requesting = true;
    void wakeLock.request("screen").then((lock) => {
      if (disposed || document.visibilityState !== "visible") return lock.release();
      sentinel = lock;
      lock.addEventListener("release", onRelease, { once: true });
      onChange(!lock.released);
    }).catch(() => {}).finally(() => { requesting = false; });
  };

  document.addEventListener("visibilitychange", sync);
  sync();
  return () => {
    disposed = true;
    document.removeEventListener("visibilitychange", sync);
    sentinel?.removeEventListener("release", onRelease);
    void sentinel?.release().catch(() => {});
    onChange(false);
  };
}
