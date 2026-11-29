import { useEffect, useState } from "react";
import { ApiError, request } from "../api";
import {
  formatDate,
  severityLabels,
  statusLabels,
  type Agent,
  type Session,
  type Ticket,
} from "../types";
import Modal from "./Modal";
import TicketComments from "./TicketComments";
import TicketTimeline from "./TicketTimeline";
export default function TicketDetail({
  ticket,
  session,
  onClose,
  onEdit,
  onAssigned,
  onExpired,
}: {
  ticket: Ticket;
  session: Session;
  onClose: () => void;
  onEdit: (ticket: Ticket) => void;
  onAssigned: (ticket: Ticket) => void;
  onExpired: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const [agents, setAgents] = useState<Agent[]>([]);
  const [assigning, setAssigning] = useState(false);
  const [error, setError] = useState("");
  const [tab, setTab] = useState<"conversation" | "history">("conversation");
  useEffect(() => {
    if (!internal) return;
    let active = true;
    request<Agent[]>("/users/agents", session.token)
      .then((data) => {
        if (active) setAgents(data);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
    return () => {
      active = false;
    };
  }, [internal, session.token, onExpired]);
  const assign = async (assigneeId: number | null) => {
    setError("");
    setAssigning(true);
    try {
      onAssigned(
        await request<Ticket>(`/tickets/${ticket.id}/assignee`, session.token, {
          method: "PUT",
          body: JSON.stringify({ assigneeId }),
        }),
      );
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(problem.message);
    } finally {
      setAssigning(false);
    }
  };
  return (
    <Modal title={ticket.code} onClose={onClose}>
      <div className="ticket-detail">
        <div className="detail-badges">
          <span className={`badge severity-${ticket.severity}`}>
            {severityLabels[ticket.severity]}
          </span>
          <span className="badge status-badge">
            {statusLabels[ticket.status]}
          </span>
        </div>
        <h3>{ticket.title}</h3>
        <p className="detail-description">{ticket.description}</p>
        <dl>
          <div>
            <dt>Empresa</dt>
            <dd>{ticket.companyName}</dd>
          </div>
          <div>
            <dt>Solicitante</dt>
            <dd>{ticket.requesterName}</dd>
          </div>
          <div>
            <dt>Responsable</dt>
            <dd>
              {internal ? (
                <span className="assignee-control">
                  <select
                    aria-label="Responsable"
                    value={ticket.assigneeId ?? ""}
                    disabled={assigning}
                    onChange={(e) =>
                      assign(e.target.value ? Number(e.target.value) : null)
                    }
                  >
                    <option value="">Sin asignar</option>
                    {agents.map((a) => (
                      <option key={a.id} value={a.id}>
                        {a.name}
                      </option>
                    ))}
                  </select>
                  {ticket.assigneeId !== session.user.id ? (
                    <button
                      type="button"
                      className="secondary"
                      disabled={assigning}
                      onClick={() => assign(session.user.id)}
                    >
                      Asignarme
                    </button>
                  ) : null}
                </span>
              ) : (
                (ticket.assigneeName ?? "Pendiente de asignación")
              )}
            </dd>
          </div>
          <div>
            <dt>Registrado</dt>
            <dd>{formatDate(ticket.createdAt)}</dd>
          </div>
        </dl>
        <div className="detail-tabs" role="tablist" aria-label="Seguimiento">
          <button
            type="button"
            role="tab"
            id={`tab-conversation-${ticket.id}`}
            aria-selected={tab === "conversation"}
            aria-controls={`panel-${ticket.id}`}
            onClick={() => setTab("conversation")}
          >
            Conversación
          </button>
          <button
            type="button"
            role="tab"
            id={`tab-history-${ticket.id}`}
            aria-selected={tab === "history"}
            aria-controls={`panel-${ticket.id}`}
            onClick={() => setTab("history")}
          >
            Historial
          </button>
        </div>
        <div
          className="detail-tabpanel"
          role="tabpanel"
          id={`panel-${ticket.id}`}
          aria-labelledby={`tab-${tab === "conversation" ? "conversation" : "history"}-${ticket.id}`}
        >
          {tab === "conversation" ? (
            <TicketComments
              ticket={ticket}
              session={session}
              onExpired={onExpired}
            />
          ) : (
            <TicketTimeline
              ticket={ticket}
              token={session.token}
              onExpired={onExpired}
            />
          )}
        </div>
        {error ? (
          <div className="error" role="alert">
            {error}
          </div>
        ) : null}
        <div className="modal-actions">
          <button className="secondary" onClick={onClose}>
            Volver a la bandeja
          </button>
          <button className="primary" onClick={() => onEdit(ticket)}>
            Editar
          </button>
        </div>
      </div>
    </Modal>
  );
}
