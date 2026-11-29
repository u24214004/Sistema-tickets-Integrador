import { useEffect, useMemo, useState } from "react";
import { request } from "../api";
import {
  addDays,
  formatDay,
  formatHours,
  limaToday,
  weekStart,
} from "../hours";
import type { Session, TimeEntry } from "../types";

/** The signed-in consultant's week, day by day. Hours are logged from each ticket. */
export default function MyHoursPage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const today = limaToday();
  const [monday, setMonday] = useState(() => weekStart(today));
  const [entries, setEntries] = useState<TimeEntry[] | null>(null);
  const [error, setError] = useState("");
  const sunday = addDays(monday, 6);

  useEffect(() => {
    let active = true;
    setEntries(null);
    setError("");
    request<TimeEntry[]>(
      `/time-entries/mine?from=${monday}&to=${sunday}`,
      session.token,
    )
      .then((data) => {
        if (active) setEntries(data);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
    return () => {
      active = false;
    };
  }, [monday, sunday, session.token, onExpired]);

  const days = useMemo(
    () =>
      Array.from({ length: 7 }, (_, i) => {
        const day = addDays(monday, i);
        const list = (entries ?? []).filter((e) => e.workDate === day);
        return {
          day,
          list,
          minutes: list.reduce((sum, e) => sum + e.minutes, 0),
        };
      }),
    [monday, entries],
  );
  const total = days.reduce((sum, d) => sum + d.minutes, 0);
  const billable = (entries ?? [])
    .filter((e) => e.billable)
    .reduce((sum, e) => sum + e.minutes, 0);

  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">ESPACIO DE TRABAJO</span>
          <h1>
            Mis horas<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            Tu semana de trabajo. Registra horas desde la pestaña Horas de cada
            ticket.
          </p>
        </div>
        <div className="week-nav" role="group" aria-label="Semana">
          <button
            className="secondary"
            onClick={() => setMonday(addDays(monday, -7))}
          >
            ← Anterior
          </button>
          <button
            className="secondary"
            disabled={monday === weekStart(today)}
            onClick={() => setMonday(weekStart(today))}
          >
            Esta semana
          </button>
          <button
            className="secondary"
            disabled={addDays(monday, 7) > today}
            onClick={() => setMonday(addDays(monday, 7))}
          >
            Siguiente →
          </button>
        </div>
      </div>
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      <section className="kpi-row" aria-label="Resumen de la semana">
        <div className="kpi">
          <span className="kpi-label">Semana</span>
          <strong className="kpi-value week-range">
            {formatDay(monday)} – {formatDay(sunday)}
          </strong>
        </div>
        <div className="kpi">
          <span className="kpi-label">Horas registradas</span>
          <strong className="kpi-value">{formatHours(total)}</strong>
        </div>
        <div className="kpi">
          <span className="kpi-label">Facturables</span>
          <strong className="kpi-value">{formatHours(billable)}</strong>
        </div>
      </section>
      <section className="tickets-panel">
        {entries === null && !error ? (
          <div className="table-message" role="status">
            <span className="spinner" />
            Cargando semana…
          </div>
        ) : (
          <ol className="week-days">
            {days.map(({ day, list, minutes }) => (
              <li key={day} className={day === today ? "today" : ""}>
                <div className="week-day-head">
                  <strong>{formatDay(day)}</strong>
                  {day === today ? <span className="you-tag">hoy</span> : null}
                  <span className="week-day-total">
                    {minutes ? formatHours(minutes) : "—"}
                  </span>
                </div>
                {list.length ? (
                  <ul>
                    {list.map((entry) => (
                      <li key={entry.id}>
                        <a href={`#/tickets/${entry.ticketId}`}>
                          <span className="hours-amount">
                            {formatHours(entry.minutes)}
                          </span>
                          <span>
                            <span className="ticket-code">
                              {entry.ticketCode}
                            </span>{" "}
                            {entry.description}
                            {entry.billable ? "" : " · No facturable"}
                          </span>
                        </a>
                      </li>
                    ))}
                  </ul>
                ) : null}
              </li>
            ))}
          </ol>
        )}
      </section>
    </main>
  );
}
