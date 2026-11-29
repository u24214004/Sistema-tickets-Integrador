import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type FormEvent,
} from "react";
import { ApiError, request } from "../api";
import { generatePassword, meetsPolicy, passwordRule } from "../passwords";
import {
  roleLabels,
  type CompanyAdmin,
  type Role,
  type Session,
  type UserAdmin,
} from "../types";
import Modal from "./Modal";

type Dialog =
  | { kind: "form"; user: UserAdmin | null }
  | { kind: "status"; user: UserAdmin }
  | { kind: "password"; user: UserAdmin };

export default function UsersPage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const [users, setUsers] = useState<UserAdmin[] | null>(null);
  const [companies, setCompanies] = useState<CompanyAdmin[]>([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const [search, setSearch] = useState("");
  const [role, setRole] = useState<"" | Role>("");
  const [status, setStatus] = useState<"active" | "inactive" | "">("active");

  const fail = useCallback(
    (failure: ApiError) => {
      if (failure.status === 401) onExpired();
      else setError(failure.message);
    },
    [onExpired],
  );
  const load = useCallback(() => {
    request<UserAdmin[]>("/users", session.token).then(setUsers).catch(fail);
  }, [session.token, fail]);
  useEffect(() => {
    load();
    request<CompanyAdmin[]>("/companies", session.token)
      .then(setCompanies)
      .catch(fail);
  }, [load, session.token, fail]);

  const visible = useMemo(() => {
    const text = search.trim().toLowerCase();
    return (users ?? []).filter(
      (u) =>
        (!role || u.role === role) &&
        (!status || u.active === (status === "active")) &&
        (!text ||
          u.name.toLowerCase().includes(text) ||
          u.email.includes(text) ||
          (u.companyName ?? "").toLowerCase().includes(text)),
    );
  }, [users, search, role, status]);

  const done = (message: string) => {
    setDialog(null);
    setNotice(message);
    load();
  };

  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">ADMINISTRACIÓN</span>
          <h1>
            Usuarios<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            Cuentas del equipo y de los clientes. Una cuenta desactivada no
            puede iniciar sesión ni recibir tickets.
          </p>
        </div>
        <button
          className="primary"
          onClick={() => {
            setNotice("");
            setDialog({ kind: "form", user: null });
          }}
        >
          Nuevo usuario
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
            <label htmlFor="user-search">Buscar</label>
            <input
              id="user-search"
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Nombre, correo o empresa"
            />
          </div>
          <div>
            <label htmlFor="user-role">Rol</label>
            <select
              id="user-role"
              value={role}
              onChange={(e) => setRole(e.target.value as "" | Role)}
            >
              <option value="">Todos los roles</option>
              <option value="INTERNO">{roleLabels.INTERNO}</option>
              <option value="CLIENTE">{roleLabels.CLIENTE}</option>
            </select>
          </div>
          <div>
            <label htmlFor="user-status">Estado</label>
            <select
              id="user-status"
              value={status}
              onChange={(e) =>
                setStatus(e.target.value as "active" | "inactive" | "")
              }
            >
              <option value="active">Activos</option>
              <option value="inactive">Desactivados</option>
              <option value="">Todos</option>
            </select>
          </div>
          <span className="scope-label">
            {users ? `${visible.length} de ${users.length} cuentas` : ""}
          </span>
        </div>
        {users === null ? (
          <div className="table-message" role="status">
            <span className="spinner" />
            Cargando usuarios…
          </div>
        ) : visible.length === 0 ? (
          <div className="table-message">
            <h3>No hay cuentas con esos filtros</h3>
          </div>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Usuario</th>
                  <th>Rol</th>
                  <th>Empresa</th>
                  <th>Estado</th>
                  <th className="numeric">Tickets a cargo</th>
                  <th>
                    <span className="sr-only">Acciones</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {visible.map((user) => {
                  const self = user.id === session.user.id;
                  return (
                    <tr key={user.id} className={user.active ? "" : "inactive"}>
                      <td>
                        <strong>{user.name}</strong>
                        {self ? <span className="you-tag">tú</span> : null}
                        <span className="cell-sub">{user.email}</span>
                      </td>
                      <td>{roleLabels[user.role]}</td>
                      <td>{user.companyName ?? "—"}</td>
                      <td>
                        <span
                          className={`badge ${user.active ? "state-active" : "state-inactive"}`}
                        >
                          {user.active ? "Activo" : "Desactivado"}
                        </span>
                      </td>
                      <td className="numeric">
                        {user.role === "INTERNO" ? user.activeAssigned : "—"}
                      </td>
                      <td className="row-actions">
                        <button
                          className="link-button"
                          onClick={() => setDialog({ kind: "form", user })}
                        >
                          Editar<span className="sr-only"> {user.name}</span>
                        </button>
                        <button
                          className="link-button"
                          onClick={() => setDialog({ kind: "password", user })}
                        >
                          Contraseña
                          <span className="sr-only"> de {user.name}</span>
                        </button>
                        {self ? null : (
                          <button
                            className="link-button"
                            onClick={() => setDialog({ kind: "status", user })}
                          >
                            {user.active ? "Desactivar" : "Activar"}
                            <span className="sr-only"> {user.name}</span>
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>
      {dialog?.kind === "form" ? (
        <UserForm
          session={session}
          user={dialog.user}
          companies={companies}
          onClose={() => setDialog(null)}
          onExpired={onExpired}
          onSaved={(saved, created) =>
            done(
              created
                ? `Cuenta de ${saved.name} creada. Comparte la contraseña inicial por un canal seguro.`
                : `Cuenta de ${saved.name} actualizada.`,
            )
          }
        />
      ) : null}
      {dialog?.kind === "status" ? (
        <StatusDialog
          session={session}
          user={dialog.user}
          onClose={() => setDialog(null)}
          onExpired={onExpired}
          onDone={(saved) =>
            done(
              `Cuenta de ${saved.name} ${saved.active ? "activada" : "desactivada"}.`,
            )
          }
        />
      ) : null}
      {dialog?.kind === "password" ? (
        <PasswordDialog
          session={session}
          user={dialog.user}
          onClose={() => setDialog(null)}
          onExpired={onExpired}
          onDone={() => done(`Contraseña de ${dialog.user.name} restablecida.`)}
        />
      ) : null}
    </main>
  );
}

function useSubmit(onExpired: () => void) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [fields, setFields] = useState<Record<string, string>>({});
  const run = async (action: () => Promise<void>) => {
    setError("");
    setFields({});
    setPending(true);
    try {
      await action();
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else {
        setError(problem.message);
        setFields(problem.fields ?? {});
      }
    } finally {
      setPending(false);
    }
  };
  return { pending, error, fields, run, setError };
}

function PasswordField({
  id,
  label,
  value,
  onChange,
  disabled,
}: {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  disabled: boolean;
}) {
  return (
    <>
      <label htmlFor={id}>{label}</label>
      <div className="input-with-action">
        <input
          id={id}
          // Visible on purpose: the administrator has to pass it on to the person.
          type="text"
          autoComplete="off"
          spellCheck={false}
          className="mono"
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
        />
        <button
          type="button"
          className="secondary"
          disabled={disabled}
          onClick={() => onChange(generatePassword())}
        >
          Generar
        </button>
      </div>
      <small className="field-hint">{passwordRule}</small>
    </>
  );
}

function UserForm({
  session,
  user,
  companies,
  onClose,
  onSaved,
  onExpired,
}: {
  session: Session;
  user: UserAdmin | null;
  companies: CompanyAdmin[];
  onClose: () => void;
  onSaved: (user: UserAdmin, created: boolean) => void;
  onExpired: () => void;
}) {
  const self = user?.id === session.user.id;
  const [name, setName] = useState(user?.name ?? "");
  const [email, setEmail] = useState(user?.email ?? "");
  const [role, setRole] = useState<Role>(user?.role ?? "CLIENTE");
  const [companyId, setCompanyId] = useState(
    user?.companyId ? String(user.companyId) : "",
  );
  const [password, setPassword] = useState(() =>
    user ? "" : generatePassword(),
  );
  const { pending, error, fields, run, setError } = useSubmit(onExpired);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!user && !meetsPolicy(password)) {
      setError(passwordRule);
      return;
    }
    void run(async () => {
      const body = {
        name: name.trim(),
        email: email.trim(),
        role,
        companyId: role === "CLIENTE" && companyId ? Number(companyId) : null,
        ...(user ? {} : { password }),
      };
      const saved = await request<UserAdmin>(
        user ? `/users/${user.id}` : "/users",
        session.token,
        { method: user ? "PUT" : "POST", body: JSON.stringify(body) },
      );
      onSaved(saved, !user);
    });
  };

  return (
    <Modal
      title={user ? "Editar usuario" : "Nuevo usuario"}
      onClose={() => !pending && onClose()}
    >
      <form className="ticket-form" onSubmit={submit}>
        <label htmlFor="user-name">Nombre completo</label>
        <input
          id="user-name"
          required
          maxLength={100}
          value={name}
          disabled={pending}
          onChange={(e) => setName(e.target.value)}
          aria-invalid={!!fields.name}
        />
        {fields.name ? (
          <small className="field-error">{fields.name}</small>
        ) : null}
        <label htmlFor="user-email">Correo</label>
        <input
          id="user-email"
          type="email"
          required
          maxLength={150}
          value={email}
          disabled={pending}
          onChange={(e) => setEmail(e.target.value)}
          aria-invalid={!!fields.email}
        />
        <small className={fields.email ? "field-error" : "field-hint"}>
          {fields.email ??
            "Es su usuario de acceso y donde recibe las notificaciones."}
        </small>
        <label htmlFor="user-role-field">Rol</label>
        <select
          id="user-role-field"
          value={role}
          disabled={pending || self}
          onChange={(e) => setRole(e.target.value as Role)}
        >
          <option value="CLIENTE">{roleLabels.CLIENTE}</option>
          <option value="INTERNO">{roleLabels.INTERNO}</option>
        </select>
        {self ? (
          <small className="field-hint">No puedes cambiar tu propio rol.</small>
        ) : null}
        {role === "CLIENTE" ? (
          <>
            <label htmlFor="user-company">Empresa</label>
            <select
              id="user-company"
              required
              value={companyId}
              disabled={pending}
              onChange={(e) => setCompanyId(e.target.value)}
            >
              <option value="">Selecciona una empresa</option>
              {companies.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </>
        ) : null}
        {user ? null : (
          <PasswordField
            id="user-password"
            label="Contraseña inicial"
            value={password}
            onChange={setPassword}
            disabled={pending}
          />
        )}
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
            {pending ? "Guardando…" : user ? "Guardar cambios" : "Crear cuenta"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function StatusDialog({
  session,
  user,
  onClose,
  onDone,
  onExpired,
}: {
  session: Session;
  user: UserAdmin;
  onClose: () => void;
  onDone: (user: UserAdmin) => void;
  onExpired: () => void;
}) {
  const activate = !user.active;
  const { pending, error, run } = useSubmit(onExpired);
  return (
    <Modal
      title={activate ? "Activar cuenta" : "Desactivar cuenta"}
      onClose={() => !pending && onClose()}
    >
      <div className="ticket-form">
        <p>
          {activate
            ? `${user.name} podrá volver a iniciar sesión.`
            : `${user.name} no podrá iniciar sesión y su sesión abierta se cerrará. Sus tickets e historial se conservan.`}
        </p>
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
          <button
            className={activate ? "primary" : "primary danger"}
            disabled={pending}
            onClick={() =>
              run(async () =>
                onDone(
                  await request<UserAdmin>(
                    `/users/${user.id}/status`,
                    session.token,
                    {
                      method: "PUT",
                      body: JSON.stringify({ active: activate }),
                    },
                  ),
                ),
              )
            }
          >
            {activate ? "Activar" : "Desactivar"}
          </button>
        </div>
      </div>
    </Modal>
  );
}

function PasswordDialog({
  session,
  user,
  onClose,
  onDone,
  onExpired,
}: {
  session: Session;
  user: UserAdmin;
  onClose: () => void;
  onDone: () => void;
  onExpired: () => void;
}) {
  const [password, setPassword] = useState(() => generatePassword());
  const { pending, error, run, setError } = useSubmit(onExpired);
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!meetsPolicy(password)) {
      setError(passwordRule);
      return;
    }
    void run(async () => {
      await request<void>(`/users/${user.id}/password`, session.token, {
        method: "PUT",
        body: JSON.stringify({ password }),
      });
      onDone();
    });
  };
  return (
    <Modal title="Restablecer contraseña" onClose={() => !pending && onClose()}>
      <form className="ticket-form" onSubmit={submit}>
        <p className="muted">
          Define una nueva contraseña para {user.name} ({user.email}) y
          compártela por un canal seguro. Podrá cambiarla en Mi perfil.
        </p>
        <PasswordField
          id="reset-password"
          label="Nueva contraseña"
          value={password}
          onChange={setPassword}
          disabled={pending}
        />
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
            {pending ? "Guardando…" : "Restablecer"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
