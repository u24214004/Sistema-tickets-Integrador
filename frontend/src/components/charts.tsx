import {
  useState,
  type FocusEvent,
  type MouseEvent,
  type ReactNode,
} from "react";

/**
 * Small dependency-free chart pieces. One validated series hue (--chart-series, #1f8a5b passes
 * chroma, lightness and 3:1 contrast on white), thin bars with a 4px rounded data end, values
 * printed at the bar tip, a hover/focus tooltip, and a table view on every card so no value
 * depends on hovering or on color.
 */

export interface BarRow {
  label: string;
  value: number;
  href?: string;
}

interface Tip {
  x: number;
  y: number;
  value: string;
  label: string;
}

function useTooltip() {
  const [tip, setTip] = useState<Tip | null>(null);
  const show = (
    target: HTMLElement,
    container: HTMLElement | null,
    value: string,
    label: string,
  ) => {
    if (!container) return;
    const box = target.getBoundingClientRect();
    const frame = container.getBoundingClientRect();
    setTip({
      x: box.left - frame.left + box.width / 2,
      y: box.top - frame.top,
      value,
      label,
    });
  };
  const node = tip ? (
    <div
      className="chart-tooltip"
      role="presentation"
      style={{ left: tip.x, top: tip.y }}
    >
      <strong>{tip.value}</strong>
      <span>{tip.label}</span>
    </div>
  ) : null;
  return { show, hide: () => setTip(null), node };
}

export function ChartCard({
  title,
  subtitle,
  columns,
  rows,
  className = "",
  children,
}: {
  title: string;
  subtitle?: string;
  columns: [string, string];
  rows: [string, string | number][];
  className?: string;
  children: ReactNode;
}) {
  const [asTable, setAsTable] = useState(false);
  return (
    <section className={`chart-card ${className}`} aria-label={title}>
      <header>
        <div>
          <h2>{title}</h2>
          {subtitle ? <span className="muted">{subtitle}</span> : null}
        </div>
        <button
          type="button"
          className="link-button"
          aria-pressed={asTable}
          onClick={() => setAsTable((value) => !value)}
        >
          {asTable ? "Ver gráfico" : "Ver tabla"}
        </button>
      </header>
      {asTable ? (
        <table className="chart-table">
          <thead>
            <tr>
              <th>{columns[0]}</th>
              <th>{columns[1]}</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(([label, value]) => (
              <tr key={label}>
                <td>{label}</td>
                <td>{value}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        children
      )}
    </section>
  );
}

/** Horizontal bars on one baseline; the caller decides the order (natural or ranked). */
export function HBarChart({
  rows,
  unit,
}: {
  rows: BarRow[];
  unit: (value: number) => string;
}) {
  const [frame, setFrame] = useState<HTMLDivElement | null>(null);
  const tooltip = useTooltip();
  const max = Math.max(1, ...rows.map((row) => row.value));
  return (
    <div className="hbar-chart" ref={setFrame} onMouseLeave={tooltip.hide}>
      {rows.map((row) => {
        const width = `${(row.value / max) * 100}%`;
        const events = {
          onMouseEnter: (e: MouseEvent<HTMLElement>) =>
            tooltip.show(e.currentTarget, frame, unit(row.value), row.label),
          onFocus: (e: FocusEvent<HTMLElement>) =>
            tooltip.show(e.currentTarget, frame, unit(row.value), row.label),
          onBlur: tooltip.hide,
          "aria-label": `${row.label}: ${unit(row.value)}`,
        };
        const bar = (
          <span className="hbar-track">
            {row.value > 0 ? (
              <span className="hbar-fill" style={{ width }} />
            ) : null}
            <span className="hbar-value">{row.value}</span>
          </span>
        );
        return row.href ? (
          <a key={row.label} className="hbar-row" href={row.href} {...events}>
            <span className="hbar-label" title={row.label}>
              {row.label}
            </span>
            {bar}
          </a>
        ) : (
          <div key={row.label} className="hbar-row" tabIndex={0} {...events}>
            <span className="hbar-label" title={row.label}>
              {row.label}
            </span>
            {bar}
          </div>
        );
      })}
      {tooltip.node}
    </div>
  );
}

/** Columns over time with clean y ticks; the tallest column is labeled, the rest live in the tooltip. */
export function ColumnChart({
  points,
  unit,
}: {
  points: { label: string; short: string; value: number }[];
  unit: (value: number) => string;
}) {
  const [frame, setFrame] = useState<HTMLDivElement | null>(null);
  const tooltip = useTooltip();
  const peak = Math.max(0, ...points.map((p) => p.value));
  const top = niceMax(peak);
  const ticks = [top, top / 2, 0];
  const peakIndex = points.findIndex((p) => p.value === peak && peak > 0);
  return (
    <div className="column-chart" ref={setFrame} onMouseLeave={tooltip.hide}>
      <div className="column-plot">
        <div className="column-grid" aria-hidden="true">
          {ticks.map((tick) => (
            <div key={tick} className="column-gridline">
              <span>{tick}</span>
            </div>
          ))}
        </div>
        <div className="column-bars">
          {points.map((point, index) => (
            <div
              key={point.label}
              className="column-slot"
              tabIndex={0}
              aria-label={`${point.label}: ${unit(point.value)}`}
              onMouseEnter={(e) =>
                tooltip.show(
                  e.currentTarget.querySelector(".column-fill") ??
                    e.currentTarget,
                  frame,
                  unit(point.value),
                  point.label,
                )
              }
              onFocus={(e) =>
                tooltip.show(
                  e.currentTarget,
                  frame,
                  unit(point.value),
                  point.label,
                )
              }
              onBlur={tooltip.hide}
            >
              {index === peakIndex ? (
                <span
                  className="column-peak"
                  style={{ bottom: `${(point.value / top) * 100}%` }}
                >
                  {point.value}
                </span>
              ) : null}
              {point.value > 0 ? (
                <span
                  className="column-fill"
                  style={{ height: `${(point.value / top) * 100}%` }}
                />
              ) : null}
            </div>
          ))}
        </div>
      </div>
      <div className="column-axis" aria-hidden="true">
        {points.map((point, index) => (
          <span key={point.label}>
            {(points.length - 1 - index) % 2 === 0 ? point.short : ""}
          </span>
        ))}
      </div>
      {tooltip.node}
    </div>
  );
}

/** Rounds the axis top up to an even, readable number (2, 4, 6, 10, 20…). */
export function niceMax(value: number): number {
  if (value <= 2) return 2;
  const magnitude = 10 ** Math.floor(Math.log10(value));
  for (const step of [1, 2, 4, 6, 8, 10]) {
    const top = step * magnitude;
    if (top >= value && top % 2 === 0) return top;
  }
  return Math.ceil(value / 2) * 2;
}
