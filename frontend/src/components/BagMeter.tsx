import { formatHours } from "../hours";
import type { Bag } from "../types";

export type BagLevel = "ok" | "warning" | "critical";

/** 80 % warns, 100 % means the bag is used up (the same thresholds as the e-mails). */
export function bagLevel(percent: number): BagLevel {
  if (percent >= 100) return "critical";
  return percent >= 80 ? "warning" : "ok";
}

const levelText: Record<BagLevel, { icon: string; label: string }> = {
  ok: { icon: "●", label: "Disponible" },
  warning: { icon: "▲", label: "Por agotarse" },
  critical: { icon: "■", label: "Agotada" },
};

/**
 * Usage meter: the fill carries the level (the series green, then warning amber, then critical red)
 * over a lighter track of the same hue. The level is always written next to it with an icon, so it
 * never depends on color alone.
 */
export default function BagMeter({
  bag,
  compact = false,
}: {
  bag: Bag;
  compact?: boolean;
}) {
  const level = bagLevel(bag.usagePercent);
  const { icon, label } = levelText[level];
  return (
    <div className={`bag-meter ${level}${compact ? " compact" : ""}`}>
      <div
        className="bag-meter-track"
        role="meter"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.min(100, bag.usagePercent)}
        aria-label={`${bag.name}: ${bag.usagePercent} % usado`}
      >
        <span
          className="bag-meter-fill"
          style={{ width: `${Math.min(100, bag.usagePercent)}%` }}
        />
      </div>
      <div className="bag-meter-legend">
        <span className="bag-level">
          <span aria-hidden="true">{icon}</span> {label} · {bag.usagePercent} %
        </span>
        <span>
          {formatHours(bag.consumedMinutes)} de{" "}
          {formatHours(bag.purchasedMinutes)}
          {bag.overflowMinutes > 0
            ? ` · +${formatHours(bag.overflowMinutes)} excedente`
            : ` · quedan ${formatHours(bag.remainingMinutes)}`}
        </span>
      </div>
    </div>
  );
}
