import { useEffect, useState } from "react";
import { request } from "../api";
import {
  formatDate,
  statusLabels,
  type Ticket,
  type TicketEvent,
  type TicketStatus,
} from "../types";

const fieldLabels: Record<string, string> = {
  empresa: "empresa",
  asunto: "asunto",
  descripcion: "descripción",
  severidad: "severidad",
};

const statusLabel = (value: string) =>
  statusLabels[value.trim() as TicketStatus] ?? value.trim();

export function describeEvent(event: TicketEvent): string {
  switch (event.action) {
    case "CREACION":
      return "Creó el ticket";
    case "CAMBIO_ESTADO": {
      const [from, to] = (event.detail ?? "").split("->");
      return to
        ? `Cambió el estado de ${statusLabel(from)} a ${statusLabel(to)}`
        : "Cambió el estado";
    }
    case "EDICION": {
      const fields = (event.detail ?? "")
        .split(",")
        .map((f) => fieldLabels[f.trim()] ?? f.trim())
        .filter(Boolean);
      return fields.length ? `Editó ${fields.join(", ")}` : "Editó el ticket";
    }
    case "HORAS_REGISTRADAS":
      return `Registró ${event.detail ?? "horas"}`;
    case "HORAS_CORREGIDAS":
      return `Corrigió un registro de horas (${event.detail ?? ""})`;
    case "HORAS_ELIMINADAS":
      return `Eliminó un registro de ${event.detail ?? "horas"}`;
    case "COMENTARIO":
      return "Comentó en la conversación";
    case "ASIGNACION":
      return !event.detail || event.detail === "Sin asignar"
        ? "Quitó el responsable"
        : `Asignó a ${event.detail}`;
    default:
      return event.action;
  }
}

export default function TicketTimeline({
  ticket,
  token,
  onExpired,
}: {
  ticket: Ticket;
  token: string;
  onExpired: () => void;
}) {
  const [events, setEvents] = useState<TicketEvent[] | null>(null);
  const [error, setError] = useState("");
  useEffect(() => {
    let active = true;
    setError("");
    request<TicketEvent[]>(`/tickets/${ticket.id}/events`, token)
      .then((data) => {
        if (active) setEvents(data);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
    return () => {
      active = false;
    };
    // The ticket object changes after each edit or assignment, refreshing the history.
  }, [ticket, token, onExpired]);
  return (
    <section className="timeline" aria-label="Historial del ticket">
      <h4>Historial</h4>
      {error ? (
        <p className="error" role="alert">
          {error}
        </p>
      ) : events === null ? (
        <p className="muted">Cargando historial…</p>
      ) : events.length === 0 ? (
        <p className="muted">Sin movimientos registrados.</p>
      ) : (
        <ol>
          {events.map((event) => (
            <li key={event.id} className={`timeline-${event.action}`}>
              <span className="timeline-text">{describeEvent(event)}</span>
              <span className="timeline-meta">
                {event.actorName} · {formatDate(event.occurredAt)}
              </span>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
