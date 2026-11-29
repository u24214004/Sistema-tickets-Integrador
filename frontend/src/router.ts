import { useEffect, useState } from "react";

/**
 * Hash routes (#/inicio, #/tickets, #/tickets/12?status=ABIERTO). The hash never reaches the
 * server, so the single JAR keeps serving index.html without extra routing rules, and links in
 * e-mails can open a ticket directly.
 */
export type Page =
  | "inicio"
  | "tickets"
  | "horas"
  | "bolsas"
  | "liquidacion"
  | "empresas"
  | "usuarios"
  | "perfil";

export interface Route {
  page: Page;
  ticketId: number | null;
  params: URLSearchParams;
}

export function parseRoute(hash: string): Route {
  const [path, query = ""] = hash.replace(/^#\/?/, "").split("?");
  const [section, id] = path.split("/");
  const params = new URLSearchParams(query);
  if (section === "tickets") {
    const ticketId = Number(id);
    return {
      page: "tickets",
      ticketId: Number.isInteger(ticketId) && ticketId > 0 ? ticketId : null,
      params,
    };
  }
  if (
    section === "horas" ||
    section === "bolsas" ||
    section === "liquidacion" ||
    section === "empresas" ||
    section === "usuarios" ||
    section === "perfil"
  ) {
    return { page: section, ticketId: null, params };
  }
  return { page: "inicio", ticketId: null, params };
}

export function navigate(path: string) {
  const target = `#${path.startsWith("/") ? path : `/${path}`}`;
  if (window.location.hash !== target) window.location.hash = target;
}

export function useRoute(): Route {
  const [hash, setHash] = useState(window.location.hash);
  useEffect(() => {
    const onChange = () => setHash(window.location.hash);
    window.addEventListener("hashchange", onChange);
    return () => window.removeEventListener("hashchange", onChange);
  }, []);
  return parseRoute(hash);
}
