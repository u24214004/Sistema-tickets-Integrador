import { useCallback, useEffect, useState } from "react";
import { ApiError, request } from "../api";
import { navigate, type Route } from "../router";
import {
  severityLabels,
  statusLabels,
  type Session,
  type Summary,
  type TicketPage,
  type Ticket,
  type TicketStatus,
  type Severity,
  type AssigneeFilter,
} from "../types";
import TicketForm from "./TicketForm";
import ReportDownloadButton from "./ReportDownloadButton";
import TicketStats from "./TicketStats";
import TicketDetail from "./TicketDetail";
import TicketTable from "./TicketTable";

const validStatus = (value: string | null) =>
  value && value in statusLabels ? value : "";
const validSeverity = (value: string | null) =>
  value && value in severityLabels ? value : "";
const validAssignee = (value: string | null): AssigneeFilter =>
  value === "me" || value === "none" ? value : "";

export default function TicketsPage({
  session,
  route,
  onExpired,
}: {
  session: Session;
  route: Route;
  onExpired: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const [data, setData] = useState<TicketPage | null>(null);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState(validStatus(route.params.get("status")));
  const [severity, setSeverity] = useState(
    validSeverity(route.params.get("severity")),
  );
  const [assignee, setAssignee] = useState<AssigneeFilter>(
    internal ? validAssignee(route.params.get("assignee")) : "",
  );
  const [pending, setPending] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<Ticket | null>(null);
  const [detail, setDetail] = useState<Ticket | null>(null);
  const [refresh, setRefresh] = useState(0);
  const [detailVersion, setDetailVersion] = useState(0);

  // Filters arriving in the URL (links from the home page) replace the current ones.
  const query = route.params.toString();
  useEffect(() => {
    const params = new URLSearchParams(query);
    setStatus(validStatus(params.get("status")));
    setSeverity(validSeverity(params.get("severity")));
    setAssignee(internal ? validAssignee(params.get("assignee")) : "");
    setPage(0);
  }, [query, internal]);

  useEffect(() => {
    let active = true;
    setPending(true);
    setError("");
    const params = new URLSearchParams({ page: String(page), size: "10" });
    if (status) params.set("status", status);
    if (severity) params.set("severity", severity);
    if (assignee) params.set("assignee", assignee);
    Promise.all([
      request<TicketPage>(`/tickets?${params}`, session.token),
      request<Summary>("/tickets/summary", session.token),
    ])
      .then(([tickets, stats]) => {
        if (active) {
          setData(tickets);
          setSummary(stats);
        }
      })
      .catch((failure) => {
        if (active) {
          setData(null);
          setSummary(null);
          if (failure.status === 401) onExpired();
          else setError(failure.message);
        }
      })
      .finally(() => {
        if (active) setPending(false);
      });
    return () => {
      active = false;
    };
  }, [session.token, page, status, severity, assignee, refresh, onExpired]);

  // The open ticket lives in the URL (#/tickets/12), so it can be linked from e-mails.
  useEffect(() => {
    if (route.ticketId === null) {
      setDetail(null);
      return;
    }
    let active = true;
    setError("");
    request<Ticket>(`/tickets/${route.ticketId}`, session.token)
      .then((ticket) => {
        if (active) setDetail(ticket);
      })
      .catch((failure: ApiError) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else {
          setError(failure.message);
          navigate("/tickets");
        }
      });
    return () => {
      active = false;
    };
  }, [route.ticketId, session.token, onExpired, detailVersion]);

  const saved = useCallback((ticket: Ticket, isEdit: boolean) => {
    setCreating(false);
    setEditing(null);
    setNotice(
      `Ticket ${ticket.code} ${isEdit ? "actualizado" : "creado"} correctamente.`,
    );
    setPage(0);
    setRefresh((value) => value + 1);
    if (isEdit) setDetail(ticket);
  }, []);
  const assigned = useCallback((ticket: Ticket) => {
    setDetail(ticket);
    setNotice(
      ticket.assigneeName
        ? `Ticket ${ticket.code} asignado a ${ticket.assigneeName}.`
        : `Ticket ${ticket.code} quedó sin responsable.`,
    );
    setRefresh((value) => value + 1);
  }, []);
  const cancelled = useCallback((ticket: Ticket) => {
    setDetail(ticket);
    setNotice(`Ticket ${ticket.code} cancelado.`);
    setRefresh((value) => value + 1);
  }, []);
  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">OPERACIÓN Y SOPORTE</span>
          <h1>
            Tickets de soporte<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            {internal
              ? "Todas las solicitudes, un solo lugar para darles seguimiento."
              : `Solicitudes de ${session.user.companyName ?? "tu empresa"}.`}
          </p>
        </div>
        <button
          className="primary"
          onClick={() => {
            setNotice("");
            setCreating(true);
          }}
        >
          Nuevo ticket
        </button>
      </div>
      <TicketStats summary={summary} pending={pending} />
      {notice ? (
        <div className="success" role="status">
          {notice}
          <button aria-label="Cerrar aviso" onClick={() => setNotice("")}>
            ×
          </button>
        </div>
      ) : null}
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      <section className="tickets-panel">
        <div className="panel-title">
          <div>
            <h2>Bandeja de solicitudes</h2>
            <span className="muted">
              Consulta el detalle de cada incidencia.
            </span>
          </div>
          <div className="panel-actions">
            <ReportDownloadButton
              token={session.token}
              status={status}
              severity={severity}
              onError={setError}
              onExpired={onExpired}
            />
            <button
              className="secondary"
              onClick={() => setRefresh((value) => value + 1)}
              disabled={pending}
            >
              Actualizar
            </button>
          </div>
        </div>
        <div className="filters">
          <div>
            <label htmlFor="status-filter">Estado</label>
            <select
              id="status-filter"
              value={status}
              onChange={(e) => {
                setStatus(e.target.value as TicketStatus);
                setPage(0);
              }}
            >
              <option value="">Todos los estados</option>
              {Object.entries(statusLabels).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label htmlFor="severity-filter">Severidad</label>
            <select
              id="severity-filter"
              value={severity}
              onChange={(e) => {
                setSeverity(e.target.value as Severity);
                setPage(0);
              }}
            >
              <option value="">Todas las severidades</option>
              {Object.entries(severityLabels).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </div>
          {internal ? (
            <div>
              <label htmlFor="assignee-filter">Responsable</label>
              <select
                id="assignee-filter"
                value={assignee}
                onChange={(e) => {
                  setAssignee(e.target.value as AssigneeFilter);
                  setPage(0);
                }}
              >
                <option value="">Todos</option>
                <option value="me">Asignados a mí</option>
                <option value="none">Sin asignar</option>
              </select>
            </div>
          ) : null}
          <span className="scope-label">
            {internal ? "Vista de todas las empresas" : "Vista de tu empresa"}
          </span>
        </div>
        <TicketTable
          data={data}
          pending={pending}
          onOpen={(ticket) => navigate(`/tickets/${ticket.id}`)}
          onPage={setPage}
        />
      </section>
      <footer className="dashboard-footer">
        TechConsulting Perú S.A.C.{" "}
        <span>Atención centralizada · Trazabilidad de solicitudes</span>
      </footer>
      {creating || editing ? (
        <TicketForm
          session={session}
          ticket={editing ?? undefined}
          onClose={() => {
            setCreating(false);
            setEditing(null);
          }}
          onSaved={saved}
          onExpired={onExpired}
        />
      ) : null}
      {detail && !editing ? (
        <TicketDetail
          ticket={detail}
          session={session}
          onAssigned={assigned}
          onCancelled={cancelled}
          onExpired={onExpired}
          onClose={() => navigate("/tickets")}
          onEdit={(ticket) => setEditing(ticket)}
          onHoursChanged={() => {
            // New totals for the hours tab label and the inbox column.
            setDetailVersion((value) => value + 1);
            setRefresh((value) => value + 1);
          }}
        />
      ) : null}
    </main>
  );
}
