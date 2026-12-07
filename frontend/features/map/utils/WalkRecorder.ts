import { ApplicationError } from "../../../lib/application/ApplicationError.ts";
import type { WalkPauseState, WalkPoint, WalkRepository } from "../types/Walk.ts";
import {
  isValidWalkPoint,
  MAX_POINTS_PER_REQUEST,
  MAX_POINTS_PER_WALK,
} from "./walk.ts";

// 걷는 동안 모은 좌표를 서버로 보내는 일을 맡는다. 보내지 못한 좌표는 남겨 두었다가 다음에 다시 보낸다.
// 서버는 같은 시각(recordedAt)의 좌표를 한 번만 쌓으므로, 응답을 못 받고 다시 보내도 중복되지 않는다.
export class WalkRecorder {
  private readonly repository: WalkRepository;
  private readonly walkId: string;
  private readonly all: WalkPoint[];
  private sent: number;
  private flushing: Promise<unknown> | null = null;
  private closedByServer = false;
  private newestPauseVersion = -1;

  constructor(
    repository: WalkRepository,
    walkId: string,
    initial: { points: readonly WalkPoint[]; sentCount: number } = {
      points: [],
      sentCount: 0,
    },
  ) {
    this.repository = repository;
    this.walkId = walkId;
    this.all = [...initial.points];
    this.sent = Math.min(initial.sentCount, this.all.length);
  }

  get points(): readonly WalkPoint[] {
    return this.all;
  }

  get sentCount(): number {
    return this.sent;
  }

  // 서버가 이 산책을 이미 닫았다(끝났거나 중단됐다). 이후 좌표는 모으지도 보내지도 않는다.
  get closed(): boolean {
    return this.closedByServer;
  }

  get pendingCount(): number {
    return this.all.length - this.sent;
  }

  // 점 하나를 모은다. 잘못된 점, 같은 시각의 점, 산책 한도(5,000개)를 넘는 점은 모으지 않고 false를 돌려준다.
  record(point: WalkPoint): boolean {
    if (this.closedByServer || !isValidWalkPoint(point)) return false;
    if (this.all.length >= MAX_POINTS_PER_WALK) return false;
    const last = this.all[this.all.length - 1];
    if (last && last.recordedAt === point.recordedAt) return false;
    this.all.push(point);
    return true;
  }

  // 아직 안 보낸 점을 100개씩 나눠 보낸다. 중간에 실패하면 보낸 만큼은 인정하고 나머지는 남기고 오류를 그대로 던진다.
  // 동시에 두 번 불러도 한 번에 하나씩만 보낸다.
  observePauseVersion(version: number): boolean {
    if (version < this.newestPauseVersion) return false;
    this.newestPauseVersion = version;
    return true;
  }

  discardPausedPoints(state: WalkPauseState): Promise<boolean> {
    if (!this.observePauseVersion(state.pauseVersion)) return Promise.resolve(false);
    const next = (this.flushing ?? Promise.resolve()).catch(() => undefined).then(() => {
      if (!this.observePauseVersion(state.pauseVersion)) return false;
      this.prunePausedPoints(state);
      return true;
    });
    this.flushing = next;
    return next;
  }

  private prunePausedPoints(state: WalkPauseState) {
    const pauseStart = state.pausedAt ? Date.parse(state.pausedAt) : Infinity;
    const windows = (state.pauses ?? []).map(({ startedAt, endedAt }) => [Date.parse(startedAt), Date.parse(endedAt)]);
    const shouldKeep = (point: WalkPoint) => {
      const time = Date.parse(point.recordedAt);
      return time < pauseStart && !windows.some(([start, end]) => time >= start && time < end);
    };
    const sent = this.all.slice(0, this.sent).filter(shouldKeep).length;
    const kept = this.all.filter(shouldKeep).map((point, index, points) => {
      const before = points[index - 1];
      const breakBefore = !!before && windows.some(([start, end]) =>
        Date.parse(before.recordedAt) < start && Date.parse(point.recordedAt) >= end,
      );
      return breakBefore ? { ...point, breakBefore: true } : point;
    });
    this.all.splice(0, this.all.length, ...kept);
    this.sent = sent;
  }

  flush(drainPaused = false): Promise<void> {
    const run = async () => {
      while (!this.closedByServer && this.sent < this.all.length) {
        const batch = this.all.slice(this.sent, this.sent + MAX_POINTS_PER_REQUEST);
        try {
          await this.repository.addPoints(this.walkId, batch, drainPaused);
        } catch (cause) {
          if (cause instanceof ApplicationError && cause.code === "WALK_CLOSED") {
            this.closedByServer = true;
          }
          throw cause;
        }
        this.sent += batch.length;
      }
    };
    const next = (this.flushing ?? Promise.resolve()).catch(() => undefined).then(run);
    this.flushing = next;
    return next;
  }
}
