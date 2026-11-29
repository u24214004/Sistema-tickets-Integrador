import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, request } from "../api";
import { formatDay, formatHours, limaToday } from "../hours";
import type { Session, Ticket, TicketHours, TimeEntry } from "../types";

/** Hours worked on a ticket. The team logs them; clients read them. */
export default function TicketHoursPanel({
  ticket,
  session,
  onExpired,
  onChanged,
}: {
  ticket: Ticket;
  session: Session;
  onExpired: () => void;
  onChanged?: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const [data, setData] = useState<TicketHours | null>(null);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState<TimeEntry | null>(null);

  const load = useCallback(() => {
    request<TicketHours>(`/tickets/${ticket.id}/time-entries`, session.token)
      .then(setData)
      .catch((failure) => {
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
  }, [ticket.id, session.token, onExpired]);
  useEffect(load, [load]);

  const changed = () => {
    setEditing(null);
    load();
    onChanged?.();
  };

  const remove = async (entry: TimeEntry) => {
    setError("");
    try {
      await request<void>(`/time-entries/${entry.id}`, session.token, {
        method: "DELETE",
      });
      changed();
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(problem.message);
    }
  };

  return (
    <section className="hours-panel" aria-label="Horas del ticket">
      {data ? (
        <div className="hours-summary">
          <div>
            <span>Total</span>
            <strong>{formatHours(data.totalMinutes)}</strong>
          </div>
          <div>
            <span>Facturables</span>
            <strong>{formatHours(data.billableMinutes)}</strong>
          </div>
          <div>
            <span>No facturables</span>
            <strong>
              {formatHours(data.totalMinutes - data.billableMinutes)}
            </strong>
          </div>
        </div>
      ) : null}
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      {data === null && !error ? (
        <p className="muted">Cargando horas…</p>
      ) : data && data.entries.length === 0 ? (
        <p className="muted comments-empty">
          {internal
            ? "Aún no hay horas registradas. Registra el trabajo realizado en este ticket."
            : "El equipo todavía no registró horas en este ticket."}
        </p>
      ) : (
        <ul className="hours-list">
          {(data?.entries ?? []).map((entry) => (
            <li key={entry.id}>
              <div className="hours-row">
                <strong className="hours-amount">
                  {formatHours(entry.minutes)}
                </strong>
                <div>
                  <span className="hours-description">{entry.description}</span>
                  <span className="cell-sub">
                    {entry.consultantName} · {formatDay(entry.workDate)}
                    {entry.billable ? "" : " · No facturable"}
                  </span>
                </div>
                {entry.editable ? (
                  <span className="row-actions">
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => setEditing(entry)}
                    >
                      Editar
                    </button>
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => remove(entry)}
                    >
                      Eliminar
                    </button>
                  </span>
                ) : null}
              </div>
            </li>
          ))}
        </ul>
      )}
      {internal ? (
        <HoursForm
          key={editing?.id ?? "new"}
          ticket={ticket}
          session={session}
          entry={editing}
          onCancel={() => setEditing(null)}
          onSaved={changed}
          onExpired={onExpired}
        />
      ) : null}
    </section>
  );
}

function HoursForm({
  ticket,
  session,
  entry,
  onCancel,
  onSaved,
  onExpired,
}: {
  ticket: Ticket;
  session: Session;
  entry: TimeEntry | null;
  onCancel: () => void;
  onSaved: () => void;
  onExpired: () => void;
}) {
  const today = limaToday();
  // Only the current month is open, as in the backend rule.
  const monthStart = `${today.slice(0, 8)}01`;
  const [workDate, setWorkDate] = useState(entry?.workDate ?? today);
  const [hours, setHours] = useState(entry ? String(entry.minutes / 60) : "1");
  const [description, setDescription] = useState(entry?.description ?? "");
  const [billable, setBillable] = useState(entry?.billable ?? true);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError("");
    const minutes = Math.round(Number(hours) * 60);
    if (!Number.isFinite(minutes) || minutes < 15 || minutes % 15 !== 0) {
      setError("Registra las horas en tramos de 15 minutos (0.25 h).");
      return;
    }
    if (!workDate || workDate > today || workDate < monthStart) {
      setError("Elige una fecha del mes en curso, hasta hoy.");
      return;
    }
    if (!description.trim()) {
      setError("Describe el trabajo realizado.");
      return;
    }
    setPending(true);
    try {
      await request(
        entry
          ? `/time-entries/${entry.id}`
          : `/tickets/${ticket.id}/time-entries`,
        session.token,
        {
          method: entry ? "PUT" : "POST",
          body: JSON.stringify({
            workDate,
            minutes,
            description: description.trim(),
            billable,
          }),
        },
      );
      if (!entry) {
        setDescription("");
        setHours("1");
      }
      onSaved();
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(Object.values(problem.fields)[0] ?? problem.message);
    } finally {
      setPending(false);
    }
  };

  return (
    <form className="hours-form" onSubmit={submit} noValidate>
      <h4>{entry ? "Corregir registro" : "Registrar horas"}</h4>
      <div className="hours-fields">
        <div>
          <label htmlFor={`hours-date-${ticket.id}`}>Fecha</label>
          <input
            id={`hours-date-${ticket.id}`}
            type="date"
            required
            min={monthStart}
            max={today}
            value={workDate}
            disabled={pending}
            onChange={(e) => setWorkDate(e.target.value)}
          />
        </div>
        <div>
          <label htmlFor={`hours-amount-${ticket.id}`}>Horas</label>
          <input
            id={`hours-amount-${ticket.id}`}
            type="number"
            required
            min={0.25}
            max={12}
            step={0.25}
            value={hours}
            disabled={pending}
            onChange={(e) => setHours(e.target.value)}
          />
        </div>
      </div>
      <label htmlFor={`hours-description-${ticket.id}`}>
        Trabajo realizado
      </label>
      <input
        id={`hours-description-${ticket.id}`}
        required
        maxLength={500}
        value={description}
        disabled={pending}
        onChange={(e) => setDescription(e.target.value)}
        placeholder="Ej. Revisión de la configuración del módulo FI"
      />
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      <div className="comment-actions">
        <label className="checkbox">
          <input
            type="checkbox"
            checked={billable}
            disabled={pending}
            onChange={(e) => setBillable(e.target.checked)}
          />
          Facturable al cliente
        </label>
        <span className="row-actions">
          {entry ? (
            <button
              type="button"
              className="secondary"
              disabled={pending}
              onClick={onCancel}
            >
              Cancelar
            </button>
          ) : null}{" "}
          <button className="primary" disabled={pending}>
            {pending ? "Guardando…" : entry ? "Guardar" : "Registrar"}
          </button>
        </span>
      </div>
    </form>
  );
}
