"use client";
import type { WalkCanvasProps } from "../utils/walkCanvas";
import { fitPoints, routeSegments } from "@/features/map/utils/walkRoutes";
import { StaticMapBackdrop } from "./StaticMapBackdrop";
import { StaticWalkActivityPins } from "./StaticWalkActivityPins";
import styles from "./WalkCanvas.module.css";

// 지도 키가 없을 때 쓰는 예시 지도. 지금 위치를 가운데에 두고 지나온 길만 그린다.
export function StaticWalkCanvas({ points, current, activities = [] }: WalkCanvasProps) {
  // 걸은 길 전체(출발점~지금 위치)가 한 화면에 보이도록 맞춘다
  const projected = fitPoints([...points, ...activities.map(({ point }) => point)]);
  const view = projected.slice(0, points.length);
  const dots = view.at(-1) ?? (current ? { x: 50, y: 50 } : null);
  return (
    <div className={styles.canvas + " " + styles.staticMap} role="img" aria-label="지나온 길을 그린 예시 지도">
      <StaticMapBackdrop />
      <svg className={styles.routes} viewBox="0 0 100 100" preserveAspectRatio="xMidYMid meet" aria-hidden="true">
        {view.length > 1 && (
          <>
            {routeSegments(view).map(({ points: segment, gap }, index) => {
              const line = segment.map((p) => `${p.x.toFixed(2)},${p.y.toFixed(2)}`).join(" ");
              return (
                <g key={index}>
                  {!gap && <polyline points={line} className={styles.casing} />}
                  <polyline points={line} className={styles.route} strokeDasharray={gap ? "1 2" : undefined} />
                </g>
              );
            })}
            <circle cx={view[0].x} cy={view[0].y} r="1.8" className={styles.startDot} />
          </>
        )}
        {dots && (
          <>
            <circle cx={dots.x} cy={dots.y} r="4.2" className={styles.halo} />
            <circle cx={dots.x} cy={dots.y} r="2" className={styles.here} />
          </>
        )}
        <StaticWalkActivityPins activities={activities} projected={projected.slice(points.length)} />
      </svg>
    </div>
  );
}
