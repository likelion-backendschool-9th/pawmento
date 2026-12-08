import { activityIconPaths, activityLabels, activityPinOffsets, type WalkActivity } from "../utils/walkActivities";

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
              {offsets[index] !== 0 && <path d={`M0 0L${offsets[index] * 8.5} 0`} stroke="white" strokeWidth=".8" />}
              <g transform={`translate(${offsets[index] * 8.5} 0)`}>
                <circle r="3.8" fill="var(--walk-photo-pin)" stroke="white" strokeWidth=".65" />
                <path d={activityIconPaths[kind]} transform="scale(.2) translate(-12 -12)" fill="none" stroke="var(--color-white)" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
              </g>
            </g>
          );
        })}
    </g>
  );
}
