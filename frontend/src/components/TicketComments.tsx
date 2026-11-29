import { useEffect, useRef, useState, type FormEvent } from "react";
import { ApiError, request } from "../api";
import {
  formatDate,
  type Session,
  type Ticket,
  type TicketComment,
} from "../types";

/** Ticket conversation. Clients never receive internal notes from the API. */
export default function TicketComments({
  ticket,
  session,
  onExpired,
}: {
  ticket: Ticket;
  session: Session;
  onExpired: () => void;
}) {
  const internalUser = session.user.role === "INTERNO";
  const [comments, setComments] = useState<TicketComment[] | null>(null);
  const [body, setBody] = useState("");
  const [internal, setInternal] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const list = useRef<HTMLOListElement>(null);

  // Like any chat, show the latest message first when the list loads or grows.
  useEffect(() => {
    if (list.current) list.current.scrollTop = list.current.scrollHeight;
  }, [comments]);

  useEffect(() => {
    let active = true;
    setComments(null);
    request<TicketComment[]>(`/tickets/${ticket.id}/comments`, session.token)
      .then((data) => {
        if (active) setComments(data);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure.status === 401) onExpired();
        else setError(failure.message);
      });
    return () => {
      active = false;
    };
  }, [ticket.id, session.token, onExpired]);

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!body.trim()) {
      setError("Escribe un comentario.");
      return;
    }
    setError("");
    setPending(true);
    try {
      const saved = await request<TicketComment>(
        `/tickets/${ticket.id}/comments`,
        session.token,
        {
          method: "POST",
          body: JSON.stringify({ body: body.trim(), internal }),
        },
      );
      setComments((list) => [...(list ?? []), saved]);
      setBody("");
      setInternal(false);
    } catch (failure) {
      const problem = failure as ApiError;
      if (problem.status === 401) onExpired();
      else setError(problem.fields.body ?? problem.message);
    } finally {
      setPending(false);
    }
  };

  return (
    <section className="comments" aria-label="Conversación del ticket">
      {comments === null && !error ? (
        <p className="muted">Cargando conversación…</p>
      ) : comments && comments.length === 0 ? (
        <p className="muted comments-empty">
          Aún no hay mensajes. Escribe el primero para coordinar la atención.
        </p>
      ) : (
        <ol className="comment-list" ref={list}>
          {(comments ?? []).map((comment) => (
            <li
              key={comment.id}
              className={[
                "comment",
                comment.authorId === session.user.id ? "own" : "",
                comment.internal ? "internal" : "",
              ].join(" ")}
            >
              <div className="comment-head">
                <strong>{comment.authorName}</strong>
                <span className="comment-role">
                  {comment.authorRole === "INTERNO" ? "Equipo" : "Cliente"}
                </span>
                {comment.internal ? (
                  <span className="comment-badge">Nota interna</span>
                ) : null}
                <time dateTime={comment.createdAt}>
                  {formatDate(comment.createdAt)}
                </time>
              </div>
              <p>{comment.body}</p>
            </li>
          ))}
        </ol>
      )}
      <form className="comment-form" onSubmit={submit}>
        <label htmlFor={`comment-${ticket.id}`}>
          {internal ? "Nota interna" : "Nuevo comentario"}
        </label>
        <textarea
          id={`comment-${ticket.id}`}
          rows={3}
          maxLength={4000}
          value={body}
          disabled={pending}
          onChange={(e) => setBody(e.target.value)}
          placeholder={
            internal
              ? "Solo la verá el equipo interno."
              : "Escribe tu mensaje para la otra parte."
          }
        />
        {error ? (
          <div className="error" role="alert">
            {error}
          </div>
        ) : null}
        <div className="comment-actions">
          {internalUser ? (
            <label className="checkbox">
              <input
                type="checkbox"
                checked={internal}
                disabled={pending}
                onChange={(e) => setInternal(e.target.checked)}
              />
              Nota interna (el cliente no la ve)
            </label>
          ) : (
            <span />
          )}
          <button className="primary" disabled={pending}>
            {pending ? "Enviando…" : internal ? "Guardar nota" : "Enviar"}
          </button>
        </div>
      </form>
    </section>
  );
}
