import { activityColors, activityIconPaths, activityLabels, activityPinOffsets, type WalkActivity } from "../utils/walkActivities";

type Props = {
  activities: readonly WalkActivity[];
  projected: readonly { x: number; y: number }[];
};

export function StaticWalkActivityPins({ activities, projected }: Props) {
  const offsets = activityPinOffsets(activities);
  return (
    <g aria-label="산책 활동 위치">
        {activities.map(({ kind }, index) => {
          const { x, y } = projected[index];
          return (
            <g key={index} transform={`translate(${x} ${y})`} data-activity={kind}>
              <title>{activityLabels[kind]}</title>
              {offsets[index] !== 0 && <path d={`M0 0L${offsets[index] * 8.5} ${kind === "photo" ? 0 : -4.3}`} stroke="white" strokeWidth=".8" />}
              <g transform={`translate(${offsets[index] * 8.5} ${kind === "photo" ? 0 : -4.3})`}>
                {kind !== "photo" && <path d="M-1.5 3L0 5l1.5-2" fill={activityColors[kind].surface} stroke="white" strokeWidth=".55" />}
                <circle r="3.8" fill={kind === "photo" ? "var(--walk-photo-pin)" : activityColors[kind].surface} stroke="white" strokeWidth=".65" />
                <path d={activityIconPaths[kind]} transform="scale(.2) translate(-12 -12)" fill="none" stroke={kind === "photo" ? "var(--color-white)" : activityColors[kind].ink} strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
              </g>
            </g>
          );
        })}
    </g>
  );
}
