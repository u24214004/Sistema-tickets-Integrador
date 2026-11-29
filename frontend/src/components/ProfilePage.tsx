import { useState, type FormEvent } from "react";
import { ApiError, request } from "../api";
import { meetsPolicy, passwordRule } from "../passwords";
import { roleLabels, type Session } from "../types";

export default function ProfilePage({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const { user } = session;
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [confirm, setConfirm] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError("");
    setNotice("");
    if (!meetsPolicy(next)) {
      setError(passwordRule);
      return;
    }
    if (next !== confirm) {
      setError("La confirmación no coincide con la nueva contraseña.");
      return;
    }
    setPending(true);
    try {
      await request<void>("/profile/password", session.token, {
        method: "PUT",
        body: JSON.stringify({ currentPassword: current, newPassword: next }),
      });
      setCurrent("");
      setNext("");
      setConfirm("");
      setNotice(
        "Contraseña actualizada. Úsala la próxima vez que inicies sesión.",
      );
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(problem.message);
    } finally {
      setPending(false);
    }
  };

  return (
    <main className="dashboard">
      <div className="page-heading">
        <div>
          <span className="eyebrow">CUENTA</span>
          <h1>
            Mi perfil<span className="heading-dot">.</span>
          </h1>
          <p className="muted">
            Tus datos de acceso. Si alguno es incorrecto, pide al equipo de
            TechConsulting que lo actualice.
          </p>
        </div>
      </div>
      <div className="profile-grid">
        <section className="chart-card" aria-label="Mis datos">
          <header>
            <div>
              <h2>Mis datos</h2>
            </div>
          </header>
          <dl className="profile-data">
            <div>
              <dt>Nombre</dt>
              <dd>{user.name}</dd>
            </div>
            <div>
              <dt>Correo</dt>
              <dd>{user.email}</dd>
            </div>
            <div>
              <dt>Rol</dt>
              <dd>{roleLabels[user.role]}</dd>
            </div>
            {user.companyName ? (
              <div>
                <dt>Empresa</dt>
                <dd>{user.companyName}</dd>
              </div>
            ) : null}
          </dl>
        </section>
        <section className="chart-card" aria-label="Cambiar contraseña">
          <header>
            <div>
              <h2>Cambiar contraseña</h2>
              <span className="muted">{passwordRule}</span>
            </div>
          </header>
          <form className="ticket-form" onSubmit={submit}>
            <label htmlFor="current-password">Contraseña actual</label>
            <input
              id="current-password"
              type="password"
              autoComplete="current-password"
              required
              value={current}
              disabled={pending}
              onChange={(e) => setCurrent(e.target.value)}
            />
            <label htmlFor="new-password">Nueva contraseña</label>
            <input
              id="new-password"
              type="password"
              autoComplete="new-password"
              required
              maxLength={72}
              value={next}
              disabled={pending}
              onChange={(e) => setNext(e.target.value)}
            />
            <label htmlFor="confirm-password">
              Confirma la nueva contraseña
            </label>
            <input
              id="confirm-password"
              type="password"
              autoComplete="new-password"
              required
              maxLength={72}
              value={confirm}
              disabled={pending}
              onChange={(e) => setConfirm(e.target.value)}
            />
            {error ? (
              <div className="error" role="alert">
                {error}
              </div>
            ) : null}
            {notice ? (
              <div className="success" role="status">
                {notice}
              </div>
            ) : null}
            <div className="modal-actions">
              <button className="primary" disabled={pending}>
                {pending ? "Guardando…" : "Cambiar contraseña"}
              </button>
            </div>
          </form>
        </section>
      </div>
    </main>
  );
}
