import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, request } from "../api";
import { formatDay, formatHours, limaToday } from "../hours";
import {
  bagStatusLabels,
  type Bag,
  type CompanyAdmin,
  type Session,
} from "../types";
import BagMeter from "./BagMeter";
import Modal from "./Modal";

export default function BagsPage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const [bags, setBags] = useState<Bag[] | null>(null);
  const [companies, setCompanies] = useState<CompanyAdmin[]>([]);
  const [companyId, setCompanyId] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [editing, setEditing] = useState<Bag | "new" | null>(null);

  const fail = useCallback(
    (failure: ApiError) => {
      if (failure.status === 401) onExpired();
      else setError(failure.message);
    },
    [onExpired],
  );
  const load = useCallback(() => {
    const query = companyId ? `?companyId=${companyId}` : "";
    request<Bag[]>(`/bags${query}`, session.token).then(setBags).catch(fail);
  }, [companyId, session.token, fail]);
  useEffect(load, [load]);
  useEffect(() => {
    request<CompanyAdmin[]>("/companies", session.token)
      .then(setCompanies)
      .catch(fail);
  }, [session.token, fail]);

  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">HORAS Y FACTURACIÓN</span>
          <h1>
            Bolsas de horas<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            Horas que compra cada empresa. Las horas facturables se descuentan
            en orden de fecha; lo que pasa de la bolsa es excedente.
          </p>
        </div>
        <button
          className="primary"
          onClick={() => {
            setNotice("");
            setEditing("new");
          }}
        >
          Nueva bolsa
        </button>
      </div>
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
        <div className="filters">
          <div>
            <label htmlFor="bag-company">Empresa</label>
            <select
              id="bag-company"
              value={companyId}
              onChange={(e) => setCompanyId(e.target.value)}
            >
              <option value="">Todas las empresas</option>
              {companies.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </div>
          <span className="scope-label">
            Aviso por correo al 80 % y al 100 %
          </span>
        </div>
        {bags === null ? (
          <div className="table-message" role="status">
            <span className="spinner" />
            Cargando bolsas…
          </div>
        ) : bags.length === 0 ? (
          <div className="table-message">
            <h3>No hay bolsas registradas</h3>
            <p>Registra la primera con “Nueva bolsa”.</p>
          </div>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Bolsa</th>
                  <th>Vigencia</th>
                  <th className="meter-col">Consumo</th>
                  <th className="numeric">Saldo</th>
                  <th>
                    <span className="sr-only">Acciones</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {bags.map((bag) => (
                  <tr key={bag.id}>
                    <td>
                      <strong>{bag.name}</strong>
                      <span className="cell-sub">{bag.companyName}</span>
                    </td>
                    <td>
                      <span
                        className={`badge bag-status ${bag.status.toLowerCase()}`}
                      >
                        {bagStatusLabels[bag.status]}
                      </span>
                      <span className="cell-sub">
                        {formatDay(bag.startsOn)} – {formatDay(bag.endsOn)}
                      </span>
                    </td>
                    <td className="meter-col">
                      <BagMeter bag={bag} compact />
                    </td>
                    <td className="numeric">
                      {formatHours(bag.remainingMinutes)}
                    </td>
                    <td className="row-actions">
                      <a
                        className="link-button"
                        href={`#/liquidacion?companyId=${bag.companyId}`}
                      >
                        Liquidación
                      </a>
                      <button
                        className="link-button"
                        onClick={() => setEditing(bag)}
                      >
                        Editar<span className="sr-only"> {bag.name}</span>
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      {editing ? (
        <BagForm
          session={session}
          bag={editing === "new" ? null : editing}
          companies={companies}
          defaultCompanyId={companyId}
          onClose={() => setEditing(null)}
          onExpired={onExpired}
          onSaved={(saved, created) => {
            setEditing(null);
            setNotice(
              `Bolsa «${saved.name}» de ${saved.companyName} ${created ? "registrada" : "actualizada"}.`,
            );
            load();
          }}
        />
      ) : null}
    </main>
  );
}

function monthName(day: string) {
  return new Intl.DateTimeFormat("es-PE", {
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  }).format(new Date(`${day}T00:00:00Z`));
}

function lastDayOfMonth(day: string) {
  const date = new Date(`${day.slice(0, 7)}-01T00:00:00Z`);
  date.setUTCMonth(date.getUTCMonth() + 1);
  date.setUTCDate(0);
  return date.toISOString().slice(0, 10);
}

function BagForm({
  session,
  bag,
  companies,
  defaultCompanyId,
  onClose,
  onSaved,
  onExpired,
}: {
  session: Session;
  bag: Bag | null;
  companies: CompanyAdmin[];
  defaultCompanyId: string;
  onClose: () => void;
  onSaved: (bag: Bag, created: boolean) => void;
  onExpired: () => void;
}) {
  const today = limaToday();
  const monthStart = `${today.slice(0, 8)}01`;
  const [companyId, setCompanyId] = useState(
    bag ? String(bag.companyId) : defaultCompanyId,
  );
  const [name, setName] = useState(bag?.name ?? `Bolsa ${monthName(today)}`);
  const [hours, setHours] = useState(
    bag ? String(bag.purchasedMinutes / 60) : "40",
  );
  const [startsOn, setStartsOn] = useState(bag?.startsOn ?? monthStart);
  const [endsOn, setEndsOn] = useState(bag?.endsOn ?? lastDayOfMonth(today));
  const [notes, setNotes] = useState(bag?.notes ?? "");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError("");
    const minutes = Math.round(Number(hours) * 60);
    if (!companyId) {
      setError("Selecciona la empresa.");
      return;
    }
    if (!Number.isFinite(minutes) || minutes < 60 || minutes % 15 !== 0) {
      setError("Indica al menos 1 hora, en tramos de 0.25 h.");
      return;
    }
    if (!startsOn || !endsOn || endsOn < startsOn) {
      setError("La vigencia debe terminar el mismo día o después de empezar.");
      return;
    }
    setPending(true);
    try {
      const saved = await request<Bag>(
        bag ? `/bags/${bag.id}` : "/bags",
        session.token,
        {
          method: bag ? "PUT" : "POST",
          body: JSON.stringify({
            companyId: Number(companyId),
            name: name.trim(),
            minutes,
            startsOn,
            endsOn,
            notes: notes.trim() || null,
          }),
        },
      );
      onSaved(saved, !bag);
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(Object.values(problem.fields)[0] ?? problem.message);
    } finally {
      setPending(false);
    }
  };

  return (
    <Modal
      title={bag ? "Editar bolsa" : "Nueva bolsa de horas"}
      onClose={() => !pending && onClose()}
    >
      <form className="ticket-form" onSubmit={submit} noValidate>
        <label htmlFor="bag-form-company">Empresa</label>
        <select
          id="bag-form-company"
          value={companyId}
          disabled={pending || !!bag}
          onChange={(e) => setCompanyId(e.target.value)}
        >
          <option value="">Selecciona una empresa</option>
          {companies.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>
        <label htmlFor="bag-form-name">Nombre</label>
        <input
          id="bag-form-name"
          maxLength={100}
          value={name}
          disabled={pending}
          onChange={(e) => setName(e.target.value)}
        />
        <div className="hours-fields three">
          <div>
            <label htmlFor="bag-form-hours">Horas compradas</label>
            <input
              id="bag-form-hours"
              type="number"
              min={1}
              step={0.25}
              value={hours}
              disabled={pending}
              onChange={(e) => setHours(e.target.value)}
            />
          </div>
          <div>
            <label htmlFor="bag-form-from">Desde</label>
            <input
              id="bag-form-from"
              type="date"
              value={startsOn}
              disabled={pending}
              onChange={(e) => setStartsOn(e.target.value)}
            />
          </div>
          <div>
            <label htmlFor="bag-form-to">Hasta</label>
            <input
              id="bag-form-to"
              type="date"
              value={endsOn}
              disabled={pending}
              onChange={(e) => setEndsOn(e.target.value)}
            />
          </div>
        </div>
        <label htmlFor="bag-form-notes">Notas (opcional)</label>
        <input
          id="bag-form-notes"
          maxLength={500}
          value={notes}
          disabled={pending}
          onChange={(e) => setNotes(e.target.value)}
          placeholder="Ej. Contrato de soporte SAP FI/CO"
        />
        <small className="field-hint">
          Una empresa no puede tener dos bolsas vigentes el mismo día.
        </small>
        {error ? (
          <div className="error" role="alert">
            {error}
          </div>
        ) : null}
        <div className="modal-actions">
          <button
            type="button"
            className="secondary"
            disabled={pending}
            onClick={onClose}
          >
            Cancelar
          </button>
          <button className="primary" disabled={pending}>
            {pending
              ? "Guardando…"
              : bag
                ? "Guardar cambios"
                : "Registrar bolsa"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
