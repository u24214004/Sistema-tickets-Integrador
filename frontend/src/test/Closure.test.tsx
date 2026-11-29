import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import TicketDetail from "../components/TicketDetail";
import type { Session, Ticket } from "../types";

const resolved: Ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "Error al guardar pedido",
  description: "No se registra la operación en SAP.",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Cliente Demo",
  assigneeId: 5,
  assigneeName: "Lucía Ramos",
  loggedMinutes: 60,
  severity: "ALTA",
  status: "RESUELTO",
  createdAt: "2026-10-13T15:00:00Z",
};

const closedTicket: Ticket = {
  ...resolved,
  status: "CERRADO",
  closedByName: "Cliente Demo",
  closedAt: "2026-11-20T15:00:00Z",
};

const session = (role: "INTERNO" | "CLIENTE"): Session => ({
  token: "demo-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: role === "INTERNO" ? 1 : 2,
    name: role === "INTERNO" ? "Equipo TechConsulting" : "Cliente Demo",
    email: "demo@demo.local",
    role,
    companyId: role === "INTERNO" ? null : 1,
  },
});

function mockApi() {
  const fetchMock = vi.fn().mockImplementation(async (url: string) => {
    let body: unknown = [];
    if (url.endsWith("/tickets/9/close")) body = closedTicket;
    if (url.endsWith("/tickets/9/reopen"))
      body = { ...resolved, status: "EN_PROCESO" };
    return { ok: true, status: 200, json: async () => body };
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

const callsTo = (fetchMock: ReturnType<typeof vi.fn>, suffix: string) =>
  fetchMock.mock.calls.filter(([url]) => String(url).endsWith(suffix));

function renderDetail(
  current: Ticket,
  role: "INTERNO" | "CLIENTE" = "CLIENTE",
) {
  const onChanged = vi.fn();
  const onClose = vi.fn();
  render(
    <TicketDetail
      ticket={current}
      session={session(role)}
      onClose={onClose}
      onEdit={() => {}}
      onAssigned={() => {}}
      onChanged={onChanged}
      onExpired={() => {}}
    />,
  );
  return { onChanged, onClose };
}

describe("Cierre de tickets por el cliente", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("pide confirmación en una ventana propia, no la del navegador", async () => {
    const fetchMock = mockApi();
    const nativeConfirm = vi.spyOn(window, "confirm");
    const { onChanged } = renderDetail(resolved);

    await userEvent.click(
      screen.getByRole("button", { name: "Cerrar ticket" }),
    );

    const dialog = screen.getByRole("alertdialog", { name: "Cerrar ticket" });
    expect(dialog).toHaveTextContent(
      "¿Confirmas que el problema quedó solucionado?",
    );
    expect(nativeConfirm).not.toHaveBeenCalled();

    await userEvent.click(
      within(dialog).getByRole("button", { name: "Volver" }),
    );

    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
    expect(callsTo(fetchMock, "/close")).toHaveLength(0);
    expect(onChanged).not.toHaveBeenCalled();
    expect(screen.getByText("Resuelto", { selector: ".badge" })).toBeVisible();
  });

  it("confirmar cierra el ticket", async () => {
    const fetchMock = mockApi();
    const { onChanged } = renderDetail(resolved);

    await userEvent.click(
      screen.getByRole("button", { name: "Cerrar ticket" }),
    );
    await userEvent.click(
      within(screen.getByRole("alertdialog")).getByRole("button", {
        name: "Sí, cerrar ticket",
      }),
    );

    expect(callsTo(fetchMock, "/close")).toHaveLength(1);
    expect(callsTo(fetchMock, "/close")[0][1]).toMatchObject({
      method: "POST",
    });
    expect(onChanged).toHaveBeenCalledWith(
      closedTicket,
      expect.stringContaining("cerrado"),
    );
  });

  it("Escape cierra solo la confirmación y no el detalle", async () => {
    const fetchMock = mockApi();
    const { onClose } = renderDetail(resolved);

    await userEvent.click(
      screen.getByRole("button", { name: "Cerrar ticket" }),
    );
    await userEvent.keyboard("{Escape}");

    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(callsTo(fetchMock, "/close")).toHaveLength(0);
  });

  it("el botón «¿Sigue fallando?» es pequeño y está lejos de las acciones principales", () => {
    mockApi();
    renderDetail(resolved);

    const reopen = screen.getByRole("button", { name: "¿Sigue fallando?" });
    const close = screen.getByRole("button", { name: "Cerrar ticket" });
    expect(reopen).toHaveClass("small-button");
    expect(close).not.toHaveClass("small-button");
    expect(reopen.closest(".modal-actions")).toBeNull();
    expect(close.closest(".modal-actions")).not.toBeNull();
  });

  it("reabrir exige contar qué sigue fallando", async () => {
    const fetchMock = mockApi();
    const { onChanged } = renderDetail(resolved);

    await userEvent.click(
      screen.getByRole("button", { name: "¿Sigue fallando?" }),
    );
    const dialog = screen.getByRole("alertdialog", {
      name: "El problema sigue",
    });
    const confirm = within(dialog).getByRole("button", {
      name: "Reabrir ticket",
    });
    expect(confirm).toBeDisabled();

    await userEvent.type(
      within(dialog).getByLabelText("¿Qué sigue fallando?"),
      "El pedido sigue sin guardarse",
    );
    await userEvent.click(confirm);

    const [call] = callsTo(fetchMock, "/reopen");
    expect(JSON.parse(String(call[1].body))).toEqual({
      reason: "El pedido sigue sin guardarse",
    });
    expect(onChanged).toHaveBeenCalledWith(
      expect.objectContaining({ status: "EN_PROCESO" }),
      expect.stringContaining("reabierto"),
    );
  });

  it("un ticket cerrado es definitivo", () => {
    mockApi();
    renderDetail(closedTicket);

    expect(screen.getByText("Cerrado", { selector: ".badge" })).toBeVisible();
    expect(
      screen.getByText(/Solución confirmada por Cliente Demo/),
    ).toBeVisible();
    for (const name of ["Cerrar ticket", "¿Sigue fallando?", "Editar"]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
  });

  it("el equipo interno no confirma la solución en nombre del cliente", () => {
    mockApi();
    renderDetail(resolved, "INTERNO");

    expect(
      screen.queryByRole("button", { name: "Cerrar ticket" }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "¿Sigue fallando?" }),
    ).not.toBeInTheDocument();
  });
});
