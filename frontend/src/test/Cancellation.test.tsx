import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import TicketDetail from "../components/TicketDetail";
import type { Session, Ticket } from "../types";

const ticket: Ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "Error al guardar pedido",
  description: "No se registra la operación en SAP.",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Cliente Demo",
  assigneeId: null,
  assigneeName: null,
  loggedMinutes: 90,
  severity: "ALTA",
  status: "EN_PROCESO",
  createdAt: "2026-10-13T15:00:00Z",
};

const cancelledTicket: Ticket = {
  ...ticket,
  status: "CANCELADO",
  cancelledByName: "Equipo TechConsulting",
  cancelledAt: "2026-11-20T15:00:00Z",
};

const session = (role: "INTERNO" | "CLIENTE"): Session => ({
  token: "demo-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: 1,
    name: role === "INTERNO" ? "Equipo TechConsulting" : "Cliente Demo",
    email: "demo@demo.local",
    role,
    companyId: role === "INTERNO" ? null : 1,
  },
});

function mockApi() {
  const fetchMock = vi.fn().mockImplementation(async (url: string) => {
    let body: unknown = [];
    if (url.endsWith("/tickets/9/cancel")) body = cancelledTicket;
    return { ok: true, status: 200, json: async () => body };
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

const cancelCalls = (fetchMock: ReturnType<typeof vi.fn>) =>
  fetchMock.mock.calls.filter(([url]) => String(url).endsWith("/cancel"));

function renderDetail(
  current: Ticket,
  role: "INTERNO" | "CLIENTE" = "INTERNO",
) {
  const onCancelled = vi.fn();
  render(
    <TicketDetail
      ticket={current}
      session={session(role)}
      onClose={() => {}}
      onEdit={() => {}}
      onAssigned={() => {}}
      onChanged={onCancelled}
      onExpired={() => {}}
    />,
  );
  return onCancelled;
}

describe("Cancelación de tickets", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("rechazar la confirmación no cambia el estado", async () => {
    const fetchMock = mockApi();
    const nativeConfirm = vi.spyOn(window, "confirm");
    const onCancelled = renderDetail(ticket);

    await userEvent.click(
      screen.getByRole("button", { name: "Cancelar ticket" }),
    );

    const dialog = screen.getByRole("alertdialog", { name: "Cancelar ticket" });
    expect(dialog).toHaveTextContent(
      "¿Cancelar este ticket? No se podrá volver a abrir",
    );
    expect(nativeConfirm).not.toHaveBeenCalled();

    await userEvent.click(
      within(dialog).getByRole("button", { name: "Volver" }),
    );

    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
    expect(cancelCalls(fetchMock)).toHaveLength(0);
    expect(onCancelled).not.toHaveBeenCalled();
    expect(screen.getByText("En proceso")).toBeVisible();
  });

  it("confirmarla cancela el ticket", async () => {
    const fetchMock = mockApi();
    const onCancelled = renderDetail(ticket);

    await userEvent.click(
      screen.getByRole("button", { name: "Cancelar ticket" }),
    );
    const confirm = within(screen.getByRole("alertdialog")).getByRole(
      "button",
      { name: "Sí, cancelar ticket" },
    );
    expect(confirm).toHaveClass("danger");
    await userEvent.click(confirm);

    expect(cancelCalls(fetchMock)).toHaveLength(1);
    expect(cancelCalls(fetchMock)[0][1]).toMatchObject({ method: "POST" });
    expect(onCancelled).toHaveBeenCalledWith(
      cancelledTicket,
      "Ticket TC-2026-00009 cancelado.",
    );
  });

  it("un ticket cancelado no se puede editar ni volver a cancelar", () => {
    mockApi();
    renderDetail(cancelledTicket);

    expect(screen.getByText("Cancelado", { selector: ".badge" })).toBeVisible();
    expect(screen.getByText(/Equipo TechConsulting ·/)).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Cancelar ticket" }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Editar" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Responsable")).not.toBeInTheDocument();
  });

  it("el cliente no ve la opción de cancelar", () => {
    mockApi();
    renderDetail(ticket, "CLIENTE");

    expect(
      screen.queryByRole("button", { name: "Cancelar ticket" }),
    ).not.toBeInTheDocument();
  });
});
