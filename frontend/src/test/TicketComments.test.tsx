import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import TicketComments from "../components/TicketComments";
import type { Session, Ticket, TicketComment } from "../types";

const ticket: Ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "VPN caída",
  description: "Sin acceso",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Valeria",
  assigneeId: null,
  assigneeName: null,
  severity: "ALTA",
  status: "ABIERTO",
  createdAt: "2026-11-28T15:00:00Z",
};
const session = (role: "INTERNO" | "CLIENTE"): Session => ({
  token: "t",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: role === "INTERNO" ? 1 : 3,
    name: role === "INTERNO" ? "Equipo" : "Valeria",
    email: "x@demo.local",
    role,
    companyId: role === "INTERNO" ? null : 1,
  },
});
const existing: TicketComment[] = [
  {
    id: 1,
    body: "No puedo ingresar",
    internal: false,
    authorId: 3,
    authorName: "Valeria",
    authorRole: "CLIENTE",
    createdAt: "2026-11-28T15:00:00Z",
  },
  {
    id: 2,
    body: "Revisar permisos",
    internal: true,
    authorId: 1,
    authorName: "Equipo",
    authorRole: "INTERNO",
    createdAt: "2026-11-28T15:05:00Z",
  },
];

describe("Conversación del ticket", () => {
  it("muestra los mensajes y marca las notas internas", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue({
          ok: true,
          status: 200,
          json: async () => existing,
        }),
    );
    render(
      <TicketComments
        ticket={ticket}
        session={session("INTERNO")}
        onExpired={vi.fn()}
      />,
    );
    const items = await screen.findAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(within(items[1]).getByText("Nota interna")).toBeVisible();
    expect(items[1]).toHaveClass("own", "internal");
  });

  it("permite al equipo guardar una nota interna", async () => {
    const saved: TicketComment = {
      ...existing[1],
      id: 3,
      body: "Escalar a SAP",
    };
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ ok: true, status: 200, json: async () => [] })
      .mockResolvedValueOnce({
        ok: true,
        status: 201,
        json: async () => saved,
      });
    vi.stubGlobal("fetch", fetchMock);
    const user = userEvent.setup();
    render(
      <TicketComments
        ticket={ticket}
        session={session("INTERNO")}
        onExpired={vi.fn()}
      />,
    );
    await screen.findByText(/Aún no hay mensajes/);
    await user.click(
      screen.getByLabelText(/Nota interna \(el cliente no la ve\)/),
    );
    await user.type(screen.getByRole("textbox"), "Escalar a SAP");
    await user.click(screen.getByRole("button", { name: "Guardar nota" }));

    expect(await screen.findByText("Escalar a SAP")).toBeVisible();
    const [url, init] = fetchMock.mock.calls[1];
    expect(url).toBe("/api/tickets/9/comments");
    expect(JSON.parse(init.body)).toEqual({
      body: "Escalar a SAP",
      internal: true,
    });
  });

  it("no ofrece notas internas al cliente", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue({ ok: true, status: 200, json: async () => [] }),
    );
    render(
      <TicketComments
        ticket={ticket}
        session={session("CLIENTE")}
        onExpired={vi.fn()}
      />,
    );
    await screen.findByText(/Aún no hay mensajes/);
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Enviar" })).toBeVisible();
  });
});
