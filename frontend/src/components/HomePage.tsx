import { useEffect, useState } from "react";
import { request } from "../api";
import {
  formatDate,
  severityLabels,
  statusLabels,
  type Bag,
  type DashboardData,
  type Session,
  type Severity,
  type TicketStatus,
} from "../types";
import { ChartCard, ColumnChart, HBarChart, type BarRow } from "./charts";
import { describeEvent } from "./TicketTimeline";
import BagMeter from "./BagMeter";
import { formatDay, formatHours } from "../hours";

const tickets = (n: number) => `${n} ${n === 1 ? "ticket" : "tickets"}`;
const dayFormat = new Intl.DateTimeFormat("es-PE", {
  day: "numeric",
  month: "short",
  timeZone: "UTC",
});
const longDayFormat = new Intl.DateTimeFormat("es-PE", {
  weekday: "long",
  day: "numeric",
  month: "long",
  timeZone: "UTC",
});

/** 5.5 → "5.5 h"; 50 → "2.1 días" (es-PE uses a decimal point). */
export function formatDuration(hours: number | null): string {
  if (hours === null) return "—";
  const number = (value: number) =>
    value.toLocaleString("es-PE", { maximumFractionDigits: 1 });
  if (hours < 1) return `${Math.max(1, Math.round(hours * 60))} min`;
  if (hours < 24) return `${number(hours)} h`;
  return `${number(hours / 24)} días`;
}

export default function HomePage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const [data, setData] = useState<DashboardData | null>(null);
  const [error, setError] = useState("");
  const [bags, setBags] = useState<Bag[] | null>(null);
  useEffect(() => {
    let active = true;
    // Bags are a side card: if they fail to load, the rest of the panel still works.
    request<Bag[]>("/bags", session.token)
      .then((value) => {
        if (active) setBags(value);
      })
      .catch(() => {
        if (active) setBags([]);
      });
    return () => {
      active = false;
    };
  }, [session.token]);
  useEffect(() => {
    let active = true;
    request<DashboardData>("/dashboard", session.token)
      .then((value) => {
        if (active) setData(value);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
    return () => {
      active = false;
    };
  }, [session.token, onExpired]);

  const count = (list: DashboardData["byStatus"], key: string) =>
    list.find((item) => item.key === key)?.count ?? 0;

  return (
    <main className="dashboard home">
      <div className="page-heading">
        <div>
          <span className="eyebrow">PANEL DE CONTROL</span>
          <h1>
            Hola, {session.user.name.split(" ")[0]}
            <span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            {internal
              ? "Así va la mesa de servicio de todas las empresas."
              : `Así van las solicitudes de ${session.user.companyName ?? "tu empresa"}.`}
          </p>
        </div>
        <a className="primary button-link" href="#/tickets">
          Ir a la bandeja
        </a>
      </div>
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      {!data ? (
        error ? null : (
          <div className="table-message" role="status">
            <span className="spinner" />
            Cargando panel…
          </div>
        )
      ) : (
        <>
          <section className="kpi-row" aria-label="Indicadores">
            <Kpi
              label="Tickets activos"
              value={
                data.total -
                count(data.byStatus, "RESUELTO") -
                count(data.byStatus, "CANCELADO") -
                count(data.byStatus, "CERRADO")
              }
              hint="Abiertos, en proceso o en espera"
              href="#/tickets"
            />
            {internal ? (
              <>
                <Kpi
                  label="Asignados a mí"
                  value={data.assignedToMe ?? 0}
                  hint="Activos a tu cargo"
                  href="#/tickets?assignee=me"
                />
                <Kpi
                  label="Sin asignar"
                  value={data.unassignedOpen ?? 0}
                  hint="Esperan un responsable"
                  href="#/tickets?assignee=none"
                />
              </>
            ) : (
              <Kpi
                label="En proceso"
                value={count(data.byStatus, "EN_PROCESO")}
                hint="El equipo los está atendiendo"
                href="#/tickets?status=EN_PROCESO"
              />
            )}
            <Kpi
              label="Resueltos"
              value={
                count(data.byStatus, "RESUELTO") +
                count(data.byStatus, "CERRADO")
              }
              hint={`De ${tickets(data.total)} en total`}
              href="#/tickets?status=RESUELTO"
            />
            <Kpi
              label="Horas este mes"
              value={formatHours(data.minutesThisMonth)}
              hint={
                internal
                  ? "Registradas por el equipo"
                  : "Dedicadas a tus solicitudes"
              }
              href={internal ? "#/horas" : undefined}
            />
            <Kpi
              label="Tiempo promedio de resolución"
              value={formatDuration(data.averageResolutionHours)}
              hint={
                data.resolvedMeasured
                  ? `Sobre ${tickets(data.resolvedMeasured)} resueltos`
                  : "Aún no hay tickets resueltos"
              }
            />
          </section>

          <div className="home-grid">
            {!internal && bags ? <MyBagCard bags={bags} /> : null}
            <TrendCard data={data} />
            <BarsCard
              title="Por estado"
              subtitle="Todos los tickets"
              rows={data.byStatus.map((item) => ({
                label: statusLabels[item.key as TicketStatus] ?? item.key,
                value: item.count,
                href: `#/tickets?status=${item.key}`,
              }))}
            />
            <BarsCard
              title="Por severidad"
              subtitle="Todos los tickets"
              rows={data.bySeverity.map((item) => ({
                label: severityLabels[item.key as Severity] ?? item.key,
                value: item.count,
                href: `#/tickets?severity=${item.key}`,
              }))}
            />
            {internal ? (
              <BarsCard
                title="Carga por consultor"
                subtitle="Tickets activos a cargo de cada uno"
                rows={data.workload.map((item) => ({
                  label: item.name,
                  value: item.count,
                  href:
                    item.id === null
                      ? "#/tickets?assignee=none"
                      : item.id === session.user.id
                        ? "#/tickets?assignee=me"
                        : undefined,
                }))}
              />
            ) : null}
            {internal ? (
              <BarsCard
                title="Tickets activos por empresa"
                subtitle="Empresas con solicitudes pendientes"
                rows={data.openByCompany.map((item) => ({
                  label: item.name,
                  value: item.count,
                }))}
                empty="No hay tickets activos."
              />
            ) : null}
            {internal && bags ? <ActiveBagsCard bags={bags} /> : null}
            <ActivityCard data={data} />
          </div>
        </>
      )}
    </main>
  );
}

function Kpi({
  label,
  value,
  hint,
  href,
}: {
  label: string;
  value: number | string;
  hint: string;
  href?: string;
}) {
  const body = (
    <>
      <span className="kpi-label">{label}</span>
      <strong className="kpi-value">{value}</strong>
      <span className="kpi-hint">{hint}</span>
    </>
  );
  return href ? (
    <a className="kpi" href={href}>
      {body}
    </a>
  ) : (
    <div className="kpi">{body}</div>
  );
}

function BarsCard({
  title,
  subtitle,
  rows,
  empty = "Sin datos.",
}: {
  title: string;
  subtitle: string;
  rows: BarRow[];
  empty?: string;
}) {
  return (
    <ChartCard
      title={title}
      subtitle={subtitle}
      columns={[title.replace(/^Por /, ""), "Tickets"]}
      rows={rows.map((row) => [row.label, row.value])}
    >
      {rows.length ? (
        <HBarChart rows={rows} unit={tickets} />
      ) : (
        <p className="muted chart-empty">{empty}</p>
      )}
    </ChartCard>
  );
}

function TrendCard({ data }: { data: DashboardData }) {
  const points = data.createdPerDay.map((day) => {
    const date = new Date(`${day.date}T00:00:00Z`);
    return {
      label: longDayFormat.format(date),
      short: dayFormat.format(date).replace(".", ""),
      value: day.count,
    };
  });
  const totalPeriod = points.reduce((sum, p) => sum + p.value, 0);
  return (
    <ChartCard
      className="wide"
      title="Tickets registrados"
      subtitle={`Últimos 14 días · ${tickets(totalPeriod)}`}
      columns={["Día", "Tickets"]}
      rows={points.map((p) => [p.label, p.value])}
    >
      <ColumnChart points={points} unit={tickets} />
    </ChartCard>
  );
}

function MyBagCard({ bags }: { bags: Bag[] }) {
  const current = bags.find((bag) => bag.status === "VIGENTE");
  return (
    <section className="chart-card my-bag" aria-label="Mi bolsa de horas">
      <header>
        <div>
          <h2>Mi bolsa de horas</h2>
          <span className="muted">
            {current
              ? `${current.name} · ${formatDay(current.startsOn)} – ${formatDay(current.endsOn)}`
              : "Sin bolsa vigente"}
          </span>
        </div>
        <a className="link-button" href="#/liquidacion">
          Ver liquidación
        </a>
      </header>
      {current ? (
        <BagMeter bag={current} />
      ) : (
        <p className="muted chart-empty">
          Tu empresa no tiene una bolsa de horas vigente. Las horas facturables
          se liquidan como excedente.
        </p>
      )}
    </section>
  );
}

function ActiveBagsCard({ bags }: { bags: Bag[] }) {
  const active = bags
    .filter((bag) => bag.status === "VIGENTE")
    .sort((a, b) => b.usagePercent - a.usagePercent);
  return (
    <section className="chart-card" aria-label="Bolsas vigentes">
      <header>
        <div>
          <h2>Bolsas vigentes</h2>
          <span className="muted">Las más consumidas primero</span>
        </div>
        <a className="link-button" href="#/bolsas">
          Ver todas
        </a>
      </header>
      {active.length ? (
        <ul className="bag-list">
          {active.slice(0, 5).map((bag) => (
            <li key={bag.id}>
              <span className="bag-list-name">
                <strong>{bag.companyName}</strong> · {bag.name}
              </span>
              <BagMeter bag={bag} compact />
            </li>
          ))}
        </ul>
      ) : (
        <p className="muted chart-empty">No hay bolsas vigentes.</p>
      )}
    </section>
  );
}

function ActivityCard({ data }: { data: DashboardData }) {
  return (
    <section
      className="chart-card activity-card"
      aria-label="Actividad reciente"
    >
      <header>
        <div>
          <h2>Actividad reciente</h2>
          <span className="muted">Últimos movimientos en los tickets</span>
        </div>
      </header>
      {data.recentActivity.length ? (
        <ol className="activity-list">
          {data.recentActivity.map((item, index) => (
            <li key={`${item.ticketId}-${item.occurredAt}-${index}`}>
              <a href={`#/tickets/${item.ticketId}`}>
                <span className="activity-text">
                  <strong>{item.actorName}</strong>{" "}
                  {describeEvent({
                    id: index,
                    action: item.action,
                    detail: item.detail,
                    actorName: item.actorName,
                    occurredAt: item.occurredAt,
                  }).replace(/^./, (c) => c.toLowerCase())}
                </span>
                <span className="activity-meta">
                  {item.ticketCode} · {item.ticketTitle} ·{" "}
                  {formatDate(item.occurredAt)}
                </span>
              </a>
            </li>
          ))}
        </ol>
      ) : (
        <p className="muted chart-empty">Todavía no hay movimientos.</p>
      )}
    </section>
  );
}
