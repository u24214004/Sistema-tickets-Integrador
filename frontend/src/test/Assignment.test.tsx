import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, it, expect, vi } from "vitest";
import App from "../App";
import { emptyDashboard } from "./fixtures";

const ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "Error al guardar pedido",
  description: "No se registra la operación en SAP.",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Cliente Demo",
  assigneeId: null as number | null,
  assigneeName: null as string | null,
  loggedMinutes: 0,
  severity: "ALTA",
  status: "ABIERTO",
  createdAt: "2026-10-13T15:00:00Z",
};

describe("Asignación de tickets", () => {
  it("permite al equipo interno asignar un responsable desde el detalle", async () => {
    const fetchMock = vi
      .fn()
      .mockImplementation(async (url: string, init?: RequestInit) => {
        let body;
        if (url.endsWith("/auth/login"))
          body = {
            token: "demo-token",
            expiresAt: "2099-01-01T00:00:00Z",
            user: {
              id: 1,
              name: "Equipo TechConsulting",
              email: "equipo@demo.local",
              role: "INTERNO",
              companyId: null,
            },
          };
        else if (url.endsWith("/dashboard")) body = emptyDashboard;
        else if (url.endsWith("/bags")) body = [];
        else if (url.endsWith("/tickets/summary"))
          body = { total: 1, open: 1, inProgress: 0, resolved: 0 };
        else if (url.endsWith("/users/agents"))
          body = [
            { id: 1, name: "Equipo TechConsulting" },
            { id: 5, name: "Lucía Ramos" },
          ];
        else if (url.endsWith("/tickets/9/events")) body = [];
        else if (url.endsWith("/tickets/9/comments")) body = [];
        else if (url.endsWith("/tickets/9/assignee"))
          body = { ...ticket, assigneeId: 5, assigneeName: "Lucía Ramos" };
        else if (url.endsWith("/tickets/9")) body = ticket;
        else
          body = {
            content: [ticket],
            totalElements: 1,
            totalPages: 1,
            number: 0,
          };
        return { ok: true, status: 200, json: async () => body };
      });
    vi.stubGlobal("fetch", fetchMock);
    const user = userEvent.setup();
    render(<App />);
    await user.type(
      screen.getByLabelText("Correo electrónico"),
      "equipo@demo.local",
    );
    await user.type(screen.getByLabelText("Contraseña"), "Demo2026!");
    await user.click(screen.getByRole("button", { name: "Iniciar sesión" }));

    await user.click(
      await screen.findByRole("link", { name: /Tickets de soporte/ }),
    );
    expect(await screen.findByLabelText("Responsable")).toBeVisible();
    await user.click(
      await screen.findByRole("button", { name: /TC-2026-00009/ }),
    );
    const dialog = await screen.findByRole("dialog");
    await within(dialog).findByRole("option", { name: "Lucía Ramos" });
    await user.selectOptions(within(dialog).getByLabelText("Responsable"), "5");

    expect(
      await screen.findByText("Ticket TC-2026-00009 asignado a Lucía Ramos."),
    ).toBeVisible();
    const assignCall = fetchMock.mock.calls.find(([url]) =>
      url.endsWith("/tickets/9/assignee"),
    );
    expect(assignCall![1].method).toBe("PUT");
    expect(JSON.parse(assignCall![1].body)).toEqual({ assigneeId: 5 });
  });
});
