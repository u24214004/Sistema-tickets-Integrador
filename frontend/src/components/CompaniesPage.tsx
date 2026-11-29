import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, request } from "../api";
import type { CompanyAdmin, Session } from "../types";
import Modal from "./Modal";

export default function CompaniesPage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const [companies, setCompanies] = useState<CompanyAdmin[] | null>(null);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [editing, setEditing] = useState<CompanyAdmin | "new" | null>(null);

  const load = useCallback(() => {
    request<CompanyAdmin[]>("/companies", session.token)
      .then(setCompanies)
      .catch((failure) => {
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
  }, [session.token, onExpired]);
  useEffect(load, [load]);

  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">ADMINISTRACIÓN</span>
          <h1>
            Empresas<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            Clientes con contrato de soporte. Cada cliente solo ve los tickets
            de su empresa.
          </p>
        </div>
        <button
          className="primary"
          onClick={() => {
            setNotice("");
            setEditing("new");
          }}
        >
          Nueva empresa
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
        {companies === null ? (
          <div className="table-message" role="status">
            <span className="spinner" />
            Cargando empresas…
          </div>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Razón social</th>
                  <th>RUC</th>
                  <th className="numeric">Usuarios</th>
                  <th className="numeric">Tickets activos</th>
                  <th>
                    <span className="sr-only">Acciones</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {companies.map((company) => (
                  <tr key={company.id}>
                    <td>
                      <strong>{company.name}</strong>
                    </td>
                    <td className="mono">{company.ruc}</td>
                    <td className="numeric">{company.users}</td>
                    <td className="numeric">{company.activeTickets}</td>
                    <td className="row-actions">
                      <button
                        className="link-button"
                        onClick={() => {
                          setNotice("");
                          setEditing(company);
                        }}
                      >
                        Editar
                        <span className="sr-only"> {company.name}</span>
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
        <CompanyForm
          session={session}
          company={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onExpired={onExpired}
          onSaved={(saved, created) => {
            setEditing(null);
            setNotice(
              `Empresa ${saved.name} ${created ? "registrada" : "actualizada"}.`,
            );
            load();
          }}
        />
      ) : null}
    </main>
  );
}

function CompanyForm({
  session,
  company,
  onClose,
  onSaved,
  onExpired,
}: {
  session: Session;
  company: CompanyAdmin | null;
  onClose: () => void;
  onSaved: (company: CompanyAdmin, created: boolean) => void;
  onExpired: () => void;
}) {
  const [ruc, setRuc] = useState(company?.ruc ?? "");
  const [name, setName] = useState(company?.name ?? "");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [fields, setFields] = useState<Record<string, string>>({});

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError("");
    setFields({});
    setPending(true);
    try {
      const saved = await request<CompanyAdmin>(
        company ? `/companies/${company.id}` : "/companies",
        session.token,
        {
          method: company ? "PUT" : "POST",
          body: JSON.stringify({ ruc: ruc.trim(), name: name.trim() }),
        },
      );
      onSaved(saved, !company);
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else {
        setError(problem.message);
        setFields(problem.fields);
      }
    } finally {
      setPending(false);
    }
  };

  return (
    <Modal
      title={company ? "Editar empresa" : "Nueva empresa"}
      onClose={() => !pending && onClose()}
    >
      <form className="ticket-form" onSubmit={submit}>
        <label htmlFor="company-ruc">RUC</label>
        <input
          id="company-ruc"
          inputMode="numeric"
          maxLength={11}
          required
          value={ruc}
          disabled={pending}
          onChange={(e) => setRuc(e.target.value.replace(/\D/g, ""))}
          placeholder="20123456789"
          aria-invalid={!!fields.ruc}
        />
        <small className={fields.ruc ? "field-error" : "field-hint"}>
          {fields.ruc ?? "11 dígitos; empieza con 10 o 20."}
        </small>
        <label htmlFor="company-name">Razón social</label>
        <input
          id="company-name"
          required
          maxLength={150}
          value={name}
          disabled={pending}
          onChange={(e) => setName(e.target.value)}
          placeholder="Ej. Minera del Sur S.A.C."
          aria-invalid={!!fields.name}
        />
        {fields.name ? (
          <small className="field-error">{fields.name}</small>
        ) : null}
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
            {pending ? "Guardando…" : company ? "Guardar cambios" : "Registrar"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
