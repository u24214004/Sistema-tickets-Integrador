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
import { formatHours } from "../hours";
import ConfirmDialog from "./ConfirmDialog";
import Modal from "./Modal";
import TicketComments from "./TicketComments";
import TicketHoursPanel from "./TicketHoursPanel";
import TicketTimeline from "./TicketTimeline";
export default function TicketDetail({
  ticket,
  session,
  onClose,
  onEdit,
  onAssigned,
  onChanged,
  onExpired,
  onHoursChanged,
}: {
  ticket: Ticket;
  session: Session;
  onClose: () => void;
  onEdit: (ticket: Ticket) => void;
  onAssigned: (ticket: Ticket) => void;
  /** The ticket changed status from the detail (cancelled, closed or reopened). */
  onChanged?: (ticket: Ticket, notice: string) => void;
  onExpired: () => void;
  onHoursChanged?: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const cancelled = ticket.status === "CANCELADO";
  const closed = ticket.status === "CERRADO";
  const final = cancelled || closed;
  const awaitingConfirmation = !internal && ticket.status === "RESUELTO";
  const [agents, setAgents] = useState<Agent[]>([]);
  const [assigning, setAssigning] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [dialog, setDialog] = useState<"close" | "reopen" | null>(null);
  const [reason, setReason] = useState("");
  const [dialogPending, setDialogPending] = useState(false);
  const [dialogError, setDialogError] = useState("");
  const [error, setError] = useState("");
  const [tab, setTab] = useState<"conversation" | "hours" | "history">(
    "conversation",
  );
  const tabs: [typeof tab, string][] = [
    ["conversation", "Conversación"],
    [
      "hours",
      `Horas${ticket.loggedMinutes ? ` · ${formatHours(ticket.loggedMinutes)}` : ""}`,
    ],
    ["history", "Historial"],
  ];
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
  const cancel = async () => {
    if (!window.confirm("¿Cancelar este ticket? No se podrá volver a abrir"))
      return;
    setError("");
    setCancelling(true);
    try {
      const updated = await request<Ticket>(
        `/tickets/${ticket.id}/cancel`,
        session.token,
        { method: "POST" },
      );
      if (onChanged) onChanged(updated, `Ticket ${updated.code} cancelado.`);
      else onAssigned(updated);
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(problem.message);
    } finally {
      setCancelling(false);
    }
  };
  const openDialog = (kind: "close" | "reopen") => {
    setReason("");
    setDialogError("");
    setDialog(kind);
  };
  const submitDialog = async () => {
    if (!dialog) return;
    setDialogError("");
    setDialogPending(true);
    try {
      const updated = await request<Ticket>(
        `/tickets/${ticket.id}/${dialog}`,
        session.token,
        dialog === "close"
          ? { method: "POST" }
          : { method: "POST", body: JSON.stringify({ reason: reason.trim() }) },
      );
      setDialog(null);
      const notice =
        dialog === "close"
          ? `Ticket ${updated.code} cerrado. ¡Gracias por confirmar!`
          : `Ticket ${updated.code} reabierto. El equipo revisará tu comentario.`;
      if (onChanged) onChanged(updated, notice);
      else onAssigned(updated);
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setDialogError(problem.message);
    } finally {
      setDialogPending(false);
    }
  };
  return (
    <Modal title={ticket.code} onClose={onClose}>
      <div className="ticket-detail">
        <div className="detail-badges">
          <span className={`badge severity-${ticket.severity}`}>
            {severityLabels[ticket.severity]}
          </span>
          <span
            className={`badge status-badge${final ? ` status-${ticket.status}` : ""}`}
          >
            {statusLabels[ticket.status]}
          </span>
        </div>
        {awaitingConfirmation ? (
          <section className="resolution-banner" aria-label="Solución">
            <p>
              El equipo marcó este ticket como resuelto. Si el problema quedó
              solucionado, ciérralo con «Cerrar ticket» al final de esta
              ventana.
            </p>
            <button
              type="button"
              className="secondary small-button"
              onClick={() => openDialog("reopen")}
            >
              ¿Sigue fallando?
            </button>
          </section>
        ) : null}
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
              {internal && !final ? (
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
                (ticket.assigneeName ??
                (final ? "Sin asignar" : "Pendiente de asignación"))
              )}
            </dd>
          </div>
          <div>
            <dt>Registrado</dt>
            <dd>{formatDate(ticket.createdAt)}</dd>
          </div>
          {cancelled ? (
            <div>
              <dt>Cancelado</dt>
              <dd>
                {ticket.cancelledByName ?? "Equipo de soporte"}
                {ticket.cancelledAt
                  ? ` · ${formatDate(ticket.cancelledAt)}`
                  : ""}
              </dd>
            </div>
          ) : null}
          {closed ? (
            <div>
              <dt>Cerrado</dt>
              <dd>
                Solución confirmada por {ticket.closedByName ?? "el cliente"}
                {ticket.closedAt ? ` · ${formatDate(ticket.closedAt)}` : ""}
              </dd>
            </div>
          ) : null}
        </dl>
        <div className="detail-tabs" role="tablist" aria-label="Seguimiento">
          {tabs.map(([key, label]) => (
            <button
              key={key}
              type="button"
              role="tab"
              id={`tab-${key}-${ticket.id}`}
              aria-selected={tab === key}
              aria-controls={`panel-${ticket.id}`}
              onClick={() => setTab(key)}
            >
              {label}
            </button>
          ))}
        </div>
        <div
          className="detail-tabpanel"
          role="tabpanel"
          id={`panel-${ticket.id}`}
          aria-labelledby={`tab-${tab}-${ticket.id}`}
        >
          {tab === "conversation" ? (
            <TicketComments
              ticket={ticket}
              session={session}
              onExpired={onExpired}
            />
          ) : tab === "hours" ? (
            <TicketHoursPanel
              ticket={ticket}
              session={session}
              onExpired={onExpired}
              onChanged={onHoursChanged}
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
          {internal && !final ? (
            <button
              className="secondary danger-text"
              disabled={cancelling}
              onClick={cancel}
            >
              {cancelling ? "Cancelando…" : "Cancelar ticket"}
            </button>
          ) : null}
          {!final ? (
            <button
              className={awaitingConfirmation ? "secondary" : "primary"}
              onClick={() => onEdit(ticket)}
            >
              Editar
            </button>
          ) : null}
          {awaitingConfirmation ? (
            <button className="primary" onClick={() => openDialog("close")}>
              Cerrar ticket
            </button>
          ) : null}
        </div>
      </div>
      {dialog === "close" ? (
        <ConfirmDialog
          title="Cerrar ticket"
          message="¿Confirmas que el problema quedó solucionado? Una vez cerrado, el ticket no se podrá volver a abrir."
          confirmLabel="Sí, cerrar ticket"
          pending={dialogPending}
          error={dialogError}
          onConfirm={submitDialog}
          onCancel={() => setDialog(null)}
        />
      ) : null}
      {dialog === "reopen" ? (
        <ConfirmDialog
          title="El problema sigue"
          message="El ticket volverá a «En proceso» y el equipo recibirá tu comentario en la conversación."
          confirmLabel="Reabrir ticket"
          pending={dialogPending}
          error={dialogError}
          canConfirm={reason.trim().length > 0}
          onConfirm={submitDialog}
          onCancel={() => setDialog(null)}
        >
          <label htmlFor={`reopen-reason-${ticket.id}`}>
            ¿Qué sigue fallando?
          </label>
          <textarea
            id={`reopen-reason-${ticket.id}`}
            rows={4}
            maxLength={4000}
            value={reason}
            disabled={dialogPending}
            onChange={(e) => setReason(e.target.value)}
          />
        </ConfirmDialog>
      ) : null}
    </Modal>
  );
}
