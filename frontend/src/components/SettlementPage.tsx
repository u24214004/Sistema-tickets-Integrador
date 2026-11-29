import { useCallback, useEffect, useState } from "react";
import { ApiError, downloadReport, request } from "../api";
import { formatDay, formatHours, limaToday } from "../hours";
import { useRoute } from "../router";
import type { CompanyAdmin, Session, Settlement } from "../types";
import BagMeter from "./BagMeter";

/** Monthly settlement: hours worked, charged to the bag, and overflow to bill separately. */
export default function SettlementPage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const internal = session.user.role === "INTERNO";
  const route = useRoute();
  const [companies, setCompanies] = useState<CompanyAdmin[]>([]);
  const [companyId, setCompanyId] = useState(
    route.params.get("companyId") ?? "",
  );
  const [month, setMonth] = useState(limaToday().slice(0, 7));
  const [data, setData] = useState<Settlement | null>(null);
  const [pending, setPending] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [error, setError] = useState("");

  const fail = useCallback(
    (failure: ApiError) => {
      if (failure.status === 401) onExpired();
      else setError(failure.message);
    },
    [onExpired],
  );

  useEffect(() => {
    if (!internal) return;
    request<CompanyAdmin[]>("/companies", session.token)
      .then((list) => {
        setCompanies(list);
        setCompanyId((current) => current || String(list[0]?.id ?? ""));
      })
      .catch(fail);
  }, [internal, session.token, fail]);

  const query = `month=${month}${internal ? `&companyId=${companyId}` : ""}`;
  useEffect(() => {
    if (!month || (internal && !companyId)) return;
    let active = true;
    setPending(true);
    setError("");
    request<Settlement>(`/settlements?${query}`, session.token)
      .then((value) => {
        if (active) setData(value);
      })
      .catch((failure) => {
        if (active) {
          setData(null);
          fail(failure);
        }
      })
      .finally(() => {
        if (active) setPending(false);
      });
    return () => {
      active = false;
    };
  }, [query, month, companyId, internal, session.token, fail]);

  const download = async () => {
    if (!data) return;
    setDownloading(true);
    setError("");
    try {
      await downloadReport(
        `/settlements/export.xlsx?${query}`,
        session.token,
        `liquidacion-${data.companyRuc}-${data.month}.xlsx`,
      );
    } catch (failure) {
      fail(failure as ApiError);
    } finally {
      setDownloading(false);
    }
  };

  const totals = data?.totals;
  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">HORAS Y FACTURACIÓN</span>
          <h1>
            Liquidación<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            {internal
              ? "Cierre mensual por empresa: horas cargadas a la bolsa y excedentes a facturar."
              : `Detalle mensual de las horas dedicadas a ${session.user.companyName ?? "tu empresa"}.`}
          </p>
        </div>
        <button
          className="primary"
          disabled={!data || downloading}
          onClick={download}
        >
          {downloading ? "Generando…" : "Descargar Excel"}
        </button>
      </div>
      {error ? (
        <div className="error" role="alert">
          {error}
        </div>
      ) : null}
      <section className="tickets-panel settlement-filters">
        <div className="filters">
          {internal ? (
            <div>
              <label htmlFor="settlement-company">Empresa</label>
              <select
                id="settlement-company"
                value={companyId}
                onChange={(e) => setCompanyId(e.target.value)}
              >
                {companies.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </div>
          ) : null}
          <div>
            <label htmlFor="settlement-month">Mes</label>
            <input
              id="settlement-month"
              type="month"
              value={month}
              max={limaToday().slice(0, 7)}
              onChange={(e) => setMonth(e.target.value)}
            />
          </div>
          <span className="scope-label">
            {data ? `${data.companyName} · RUC ${data.companyRuc}` : ""}
          </span>
        </div>
      </section>
      {pending && !data ? (
        <div className="table-message" role="status">
          <span className="spinner" />
          Calculando liquidación…
        </div>
      ) : data && totals ? (
        <>
          <section className="kpi-row" aria-label="Totales del mes">
            <Kpi label="Horas trabajadas" minutes={totals.totalMinutes} />
            <Kpi
              label="Cargadas a la bolsa"
              minutes={totals.bagMinutes}
              hint={`De ${formatHours(totals.billableMinutes)} facturables`}
            />
            <Kpi
              label="Excedentes a facturar"
              minutes={totals.overflowMinutes}
              hint="Fuera de la bolsa o sin bolsa"
            />
            <Kpi
              label="No facturables"
              minutes={totals.nonBillableMinutes}
              hint="Trabajo interno, sin cargo"
            />
          </section>
          {data.bags.length ? (
            <section
              className="chart-card bag-cards"
              aria-label="Bolsas del mes"
            >
              {data.bags.map((bag) => (
                <div key={bag.id}>
                  <h2>{bag.name}</h2>
                  <span className="muted">
                    {formatDay(bag.startsOn)} – {formatDay(bag.endsOn)}
                  </span>
                  <BagMeter bag={bag} />
                </div>
              ))}
            </section>
          ) : (
            <div className="error soft" role="status">
              {data.companyName} no tiene bolsa de horas en este mes: todas las
              horas facturables son excedente.
            </div>
          )}
          <section className="tickets-panel" aria-label="Detalle de horas">
            {data.rows.length === 0 ? (
              <div className="table-message">
                <h3>No hay horas registradas en este mes</h3>
              </div>
            ) : (
              <div className="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th>Fecha</th>
                      <th>Ticket / trabajo</th>
                      <th>Consultor</th>
                      <th className="numeric">Horas</th>
                      <th>Cargo</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.rows.map((row) => (
                      <tr key={row.entryId}>
                        <td className="date-cell">{formatDay(row.workDate)}</td>
                        <td>
                          <span className="ticket-code">{row.ticketCode}</span>{" "}
                          {row.ticketTitle}
                          <span className="cell-sub">{row.description}</span>
                        </td>
                        <td>{row.consultantName}</td>
                        <td className="numeric">{formatHours(row.minutes)}</td>
                        <td>
                          {!row.billable ? (
                            <span className="cell-note">No facturable</span>
                          ) : row.overflowMinutes === 0 ? (
                            row.bagName
                          ) : row.bagMinutes === 0 ? (
                            <span className="overflow-tag">
                              Excedente
                              {row.bagName === "Sin bolsa"
                                ? " (sin bolsa)"
                                : ""}
                            </span>
                          ) : (
                            <>
                              {formatHours(row.bagMinutes)} bolsa ·{" "}
                              <span className="overflow-tag">
                                {formatHours(row.overflowMinutes)} excedente
                              </span>
                            </>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      ) : null}
    </main>
  );
}

function Kpi({
  label,
  minutes,
  hint,
}: {
  label: string;
  minutes: number;
  hint?: string;
}) {
  return (
    <div className="kpi">
      <span className="kpi-label">{label}</span>
      <strong className="kpi-value">{formatHours(minutes)}</strong>
      {hint ? <span className="kpi-hint">{hint}</span> : null}
    </div>
  );
}
