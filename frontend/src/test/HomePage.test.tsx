import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import HomePage, { formatDuration } from "../components/HomePage";
import TicketsPage from "../components/TicketsPage";
import { niceMax } from "../components/charts";
import { parseRoute } from "../router";
import type { DashboardData, Session } from "../types";
import { emptyDashboard } from "./fixtures";

const internal: Session = {
  token: "t",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: 1,
    name: "Equipo TechConsulting",
    email: "equipo@demo.local",
    role: "INTERNO",
    companyId: null,
  },
};
const client: Session = {
  ...internal,
  user: {
    id: 3,
    name: "Valeria Mendoza",
    email: "cliente@demo.local",
    role: "CLIENTE",
    companyId: 1,
    companyName: "Andina",
  },
};

const data: DashboardData = {
  ...emptyDashboard,
  total: 6,
  byStatus: [
    { key: "ABIERTO", count: 3 },
    { key: "EN_PROCESO", count: 1 },
    { key: "EN_ESPERA", count: 0 },
    { key: "RESUELTO", count: 2 },
  ],
  averageResolutionHours: 30,
  resolvedMeasured: 2,
  assignedToMe: 1,
  unassignedOpen: 2,
  workload: [
    { id: 5, name: "Lucía Ramos", count: 2 },
    { id: 1, name: "Equipo TechConsulting", count: 1 },
    { id: null, name: "Sin asignar", count: 2 },
  ],
  openByCompany: [{ id: 1, name: "Andina Industrial S.A.C.", count: 4 }],
  recentActivity: [
    {
      ticketId: 9,
      ticketCode: "TC-2026-00009",
      ticketTitle: "VPN caída",
      action: "CAMBIO_ESTADO",
      detail: "ABIERTO -> EN_PROCESO",
      actorName: "Lucía Ramos",
      occurredAt: "2026-11-28T15:00:00Z",
    },
  ],
};

function mockFetch(body: unknown, bags: unknown[] = []) {
  const fetchMock = vi.fn().mockImplementation(async (url: string) => ({
    ok: true,
    status: 200,
    json: async () => (url.endsWith("/bags") ? bags : body),
  }));
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("Rutas", () => {
  it("interpreta la página, el ticket y los filtros del hash", () => {
    expect(parseRoute("").page).toBe("inicio");
    expect(parseRoute("#/desconocida").page).toBe("inicio");
    const route = parseRoute("#/tickets/12?status=ABIERTO");
    expect(route.page).toBe("tickets");
    expect(route.ticketId).toBe(12);
    expect(route.params.get("status")).toBe("ABIERTO");
    expect(parseRoute("#/tickets/abc").ticketId).toBeNull();
  });
});

describe("Panel de inicio", () => {
  it("muestra indicadores y gráficos enlazados a la bandeja filtrada", async () => {
    mockFetch(data);
    render(<HomePage session={internal} onExpired={vi.fn()} />);

    const kpis = await screen.findByRole("region", { name: "Indicadores" });
    const active = within(kpis).getByRole("link", { name: /Tickets activos/ });
    expect(active).toHaveTextContent("4");
    expect(
      within(kpis).getByRole("link", { name: /Asignados a mí/ }),
    ).toHaveAttribute("href", "#/tickets?assignee=me");
    expect(within(kpis).getByText("1.3 días")).toBeVisible();

    const byStatus = screen.getByRole("region", { name: "Por estado" });
    expect(
      within(byStatus).getByRole("link", { name: "Resuelto: 2 tickets" }),
    ).toHaveAttribute("href", "#/tickets?status=RESUELTO");

    const workload = screen.getByRole("region", {
      name: "Carga por consultor",
    });
    expect(
      within(workload).getByRole("link", { name: "Sin asignar: 2 tickets" }),
    ).toHaveAttribute("href", "#/tickets?assignee=none");

    expect(
      screen.getByRole("link", { name: /Lucía Ramos cambió el estado/ }),
    ).toHaveAttribute("href", "#/tickets/9");
  });

  it("ofrece cada gráfico como tabla", async () => {
    mockFetch(data);
    const user = userEvent.setup();
    render(<HomePage session={internal} onExpired={vi.fn()} />);
    const card = await screen.findByRole("region", { name: "Por estado" });
    await user.click(within(card).getByRole("button", { name: "Ver tabla" }));
    const rows = within(card).getAllByRole("row");
    expect(rows.map((row) => row.textContent)).toEqual([
      "estadoTickets",
      "Abierto3",
      "En proceso1",
      "En espera0",
      "Resuelto2",
    ]);
  });

  it("no muestra secciones internas al cliente", async () => {
    mockFetch({ ...data, workload: [], openByCompany: [], assignedToMe: null });
    render(<HomePage session={client} onExpired={vi.fn()} />);
    await screen.findByRole("region", { name: "Indicadores" });
    expect(
      screen.queryByRole("region", { name: "Carga por consultor" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByText("Asignados a mí")).not.toBeInTheDocument();
    expect(screen.getByText(/solicitudes de Andina/)).toBeVisible();
  });

  it("formatea duraciones y redondea el eje", () => {
    expect(formatDuration(null)).toBe("—");
    expect(formatDuration(0.25)).toBe("15 min");
    expect(formatDuration(5.5)).toBe("5.5 h");
    expect(formatDuration(36)).toBe("1.5 días");
    expect(niceMax(0)).toBe(2);
    expect(niceMax(3)).toBe(4);
    expect(niceMax(7)).toBe(8);
    expect(niceMax(13)).toBe(20);
  });
});

describe("Bandeja enlazada", () => {
  it("abre el ticket indicado en la URL y aplica los filtros recibidos", async () => {
    const ticket = {
      id: 9,
      code: "TC-2026-00009",
      title: "VPN caída",
      description: "Sin acceso",
      companyId: 1,
      companyName: "Andina",
      requesterName: "Valeria",
      assigneeId: null,
      assigneeName: null,
      loggedMinutes: 0,
      severity: "ALTA",
      status: "ABIERTO",
      createdAt: "2026-11-28T15:00:00Z",
    };
    const fetchMock = vi.fn().mockImplementation(async (url: string) => ({
      ok: true,
      status: 200,
      json: async () =>
        url.endsWith("/tickets/9")
          ? ticket
          : url.endsWith("/events") ||
              url.endsWith("/agents") ||
              url.endsWith("/comments")
            ? []
            : url.endsWith("/summary")
              ? { total: 1, open: 1, inProgress: 0, resolved: 0 }
              : {
                  content: [ticket],
                  totalElements: 1,
                  totalPages: 1,
                  number: 0,
                },
    }));
    vi.stubGlobal("fetch", fetchMock);

    render(
      <TicketsPage
        session={internal}
        route={parseRoute("#/tickets/9?status=ABIERTO&assignee=none")}
        onExpired={vi.fn()}
      />,
    );

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("VPN caída")).toBeVisible();
    const listCall = fetchMock.mock.calls
      .map(([url]) => url as string)
      .find((url) => url.includes("/tickets?"));
    expect(listCall).toContain("status=ABIERTO");
    expect(listCall).toContain("assignee=none");
  });
});
