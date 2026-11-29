import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import MyHoursPage from "../components/MyHoursPage";
import TicketHoursPanel from "../components/TicketHoursPanel";
import {
  addDays,
  formatHours,
  isOpenMonth,
  limaToday,
  weekStart,
} from "../hours";
import type { Session, Ticket, TicketHours, TimeEntry } from "../types";

const ticket: Ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "VPN caída",
  description: "Sin acceso",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Valeria",
  assigneeId: 5,
  assigneeName: "Lucía Ramos",
  loggedMinutes: 135,
  severity: "ALTA",
  status: "EN_PROCESO",
  createdAt: "2026-11-28T15:00:00Z",
};
const session = (role: "INTERNO" | "CLIENTE"): Session => ({
  token: "t",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: role === "INTERNO" ? 5 : 3,
    name: role === "INTERNO" ? "Lucía Ramos" : "Valeria",
    email: "x@demo.local",
    role,
    companyId: role === "INTERNO" ? null : 1,
  },
});
const today = limaToday();
const entry = (over: Partial<TimeEntry>): TimeEntry => ({
  id: 1,
  ticketId: 9,
  ticketCode: "TC-2026-00009",
  ticketTitle: "VPN caída",
  consultantId: 5,
  consultantName: "Lucía Ramos",
  workDate: today,
  minutes: 90,
  description: "Revisión del periodo",
  billable: true,
  editable: true,
  ...over,
});
const hours: TicketHours = {
  entries: [
    entry({}),
    entry({ id: 2, minutes: 45, billable: false, description: "Coordinación" }),
  ],
  totalMinutes: 135,
  billableMinutes: 90,
};

describe("Utilidades de horas", () => {
  it("formatea horas y calcula semanas y meses abiertos", () => {
    expect(formatHours(90)).toBe("1.5 h");
    expect(formatHours(45)).toBe("0.75 h");
    expect(formatHours(0)).toBe("0 h");
    expect(weekStart("2026-11-28")).toBe("2026-11-23"); // Saturday → Monday
    expect(weekStart("2026-11-29")).toBe("2026-11-23"); // Sunday → previous Monday
    expect(addDays("2026-11-30", 1)).toBe("2026-12-01");
    expect(isOpenMonth("2026-11-02", "2026-11-28")).toBe(true);
    expect(isOpenMonth("2026-10-31", "2026-11-28")).toBe(false);
    expect(isOpenMonth("2026-11-29", "2026-11-28")).toBe(false);
  });
});

describe("Horas del ticket", () => {
  it("el cliente ve los totales y el detalle sin poder registrar", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        status: 200,
        json: async () => ({
          ...hours,
          entries: hours.entries.map((e) => ({ ...e, editable: false })),
        }),
      }),
    );
    render(
      <TicketHoursPanel
        ticket={ticket}
        session={session("CLIENTE")}
        onExpired={vi.fn()}
      />,
    );
    expect(await screen.findByText("Revisión del periodo")).toBeVisible();
    expect(screen.getByText("2.25 h")).toBeVisible();
    expect(screen.queryByRole("button", { name: "Registrar" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Editar" })).toBeNull();
  });

  it("el consultor registra horas en tramos de 15 minutos", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        json: async () => ({
          entries: [],
          totalMinutes: 0,
          billableMinutes: 0,
        }),
      })
      .mockResolvedValueOnce({
        ok: true,
        status: 201,
        json: async () => entry({}),
      })
      .mockResolvedValue({ ok: true, status: 200, json: async () => hours });
    vi.stubGlobal("fetch", fetchMock);
    const onChanged = vi.fn();
    const user = userEvent.setup();
    render(
      <TicketHoursPanel
        ticket={ticket}
        session={session("INTERNO")}
        onExpired={vi.fn()}
        onChanged={onChanged}
      />,
    );
    await screen.findByText(/Aún no hay horas/);

    const amount = screen.getByLabelText("Horas");
    await user.clear(amount);
    await user.type(amount, "0.3");
    await user.type(screen.getByLabelText("Trabajo realizado"), "Ajuste");
    await user.click(screen.getByRole("button", { name: "Registrar" }));
    expect(screen.getByRole("alert")).toHaveTextContent("tramos de 15 minutos");

    await user.clear(amount);
    await user.type(amount, "1.5");
    await user.click(screen.getByRole("button", { name: "Registrar" }));
    expect(await screen.findByText("Revisión del periodo")).toBeVisible();
    const [url, init] = fetchMock.mock.calls[1];
    expect(url).toBe("/api/tickets/9/time-entries");
    expect(JSON.parse(init.body)).toEqual({
      workDate: today,
      minutes: 90,
      description: "Ajuste",
      billable: true,
    });
    expect(onChanged).toHaveBeenCalled();
  });
});

describe("Mis horas", () => {
  it("agrupa la semana por día con totales y enlaces al ticket", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => hours.entries,
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MyHoursPage session={session("INTERNO")} onExpired={vi.fn()} />);

    expect(await screen.findByText("hoy")).toBeVisible();
    const summary = screen.getByRole("region", {
      name: "Resumen de la semana",
    });
    expect(within(summary).getByText("2.25 h")).toBeVisible();
    expect(within(summary).getByText("1.5 h")).toBeVisible();
    expect(
      screen.getByRole("link", { name: /Coordinación · No facturable/ }),
    ).toHaveAttribute("href", "#/tickets/9");
    expect(fetchMock.mock.calls[0][0]).toBe(
      `/api/time-entries/mine?from=${weekStart(today)}&to=${addDays(weekStart(today), 6)}`,
    );
  });
});
