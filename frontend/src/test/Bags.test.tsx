import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import BagMeter, { bagLevel } from "../components/BagMeter";
import BagsPage from "../components/BagsPage";
import HomePage from "../components/HomePage";
import SettlementPage from "../components/SettlementPage";
import { limaToday } from "../hours";
import type { Bag, Session, Settlement } from "../types";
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
const bag = (over: Partial<Bag> = {}): Bag => ({
  id: 1,
  companyId: 1,
  companyName: "Andina Industrial S.A.C.",
  name: "Bolsa noviembre 2026",
  purchasedMinutes: 2400,
  consumedMinutes: 1920,
  remainingMinutes: 480,
  overflowMinutes: 0,
  usagePercent: 80,
  startsOn: "2026-11-01",
  endsOn: "2026-11-30",
  status: "VIGENTE",
  notes: null,
  ...over,
});
const companies = [
  {
    id: 1,
    name: "Andina Industrial S.A.C.",
    ruc: "20100000001",
    users: 2,
    activeTickets: 3,
  },
];

function routes(
  map: Record<string, unknown>,
  onWrite?: (url: string, init: RequestInit) => unknown,
) {
  const fetchMock = vi
    .fn()
    .mockImplementation(async (url: string, init?: RequestInit) => {
      if (init?.method && init.method !== "GET" && onWrite)
        return { ok: true, status: 201, json: async () => onWrite(url, init) };
      const key = Object.keys(map).find((path) => url.includes(path));
      return { ok: true, status: 200, json: async () => (key ? map[key] : []) };
    });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("Medidor de bolsa", () => {
  it("indica el nivel con texto además del color", () => {
    expect(bagLevel(79)).toBe("ok");
    expect(bagLevel(80)).toBe("warning");
    expect(bagLevel(100)).toBe("critical");

    const { rerender } = render(<BagMeter bag={bag()} />);
    expect(screen.getByText(/Por agotarse · 80 %/)).toBeVisible();
    expect(screen.getByText(/32 h de 40 h · quedan 8 h/)).toBeVisible();
    expect(screen.getByRole("meter")).toHaveAttribute("aria-valuenow", "80");

    rerender(
      <BagMeter
        bag={bag({
          usagePercent: 125,
          consumedMinutes: 3000,
          remainingMinutes: 0,
          overflowMinutes: 600,
        })}
      />,
    );
    expect(screen.getByText(/Agotada · 125 %/)).toBeVisible();
    expect(screen.getByText(/\+10 h excedente/)).toBeVisible();
    // The bar never draws past its track.
    expect(screen.getByRole("meter")).toHaveAttribute("aria-valuenow", "100");
  });
});

describe("Bolsas de horas", () => {
  it("lista las bolsas y registra una nueva", async () => {
    const fetchMock = routes(
      { "/bags": [bag()], "/companies": companies },
      (_url, init) => ({
        ...bag({ id: 2 }),
        ...JSON.parse(String(init.body)),
      }),
    );
    const user = userEvent.setup();
    render(<BagsPage session={internal} onExpired={vi.fn()} />);
    expect(
      await screen.findByRole("button", {
        name: /Editar Bolsa noviembre 2026/,
      }),
    ).toBeVisible();

    await user.click(screen.getByRole("button", { name: "Nueva bolsa" }));
    const dialog = screen.getByRole("dialog");
    await user.selectOptions(within(dialog).getByLabelText("Empresa"), "1");
    const hours = within(dialog).getByLabelText("Horas compradas");
    await user.clear(hours);
    await user.type(hours, "20");
    await user.click(
      within(dialog).getByRole("button", { name: "Registrar bolsa" }),
    );

    expect(await screen.findByText(/registrada/)).toBeVisible();
    const post = fetchMock.mock.calls.find(
      ([, init]) => init?.method === "POST",
    );
    const body = JSON.parse(post?.[1].body);
    expect(post?.[0]).toBe("/api/bags");
    expect(body.companyId).toBe(1);
    expect(body.minutes).toBe(1200);
    expect(body.startsOn).toBe(`${limaToday().slice(0, 8)}01`);
  });
});

describe("Liquidación", () => {
  const settlement: Settlement = {
    companyId: 1,
    companyName: "Andina Industrial S.A.C.",
    companyRuc: "20100000001",
    month: "2026-11",
    from: "2026-11-01",
    to: "2026-11-30",
    totals: {
      totalMinutes: 105,
      billableMinutes: 75,
      nonBillableMinutes: 30,
      bagMinutes: 60,
      overflowMinutes: 15,
    },
    bags: [
      bag({
        purchasedMinutes: 60,
        consumedMinutes: 75,
        remainingMinutes: 0,
        overflowMinutes: 15,
        usagePercent: 125,
      }),
    ],
    rows: [
      {
        entryId: 7,
        workDate: "2026-11-28",
        ticketCode: "TC-2026-00001",
        ticketTitle: "Factura",
        consultantName: "Lucía Ramos",
        description: "Cierre",
        minutes: 30,
        billable: true,
        bagName: "Bolsa noviembre 2026",
        bagMinutes: 15,
        overflowMinutes: 15,
      },
    ],
  };

  it("el cliente ve su liquidación sin elegir empresa", async () => {
    const fetchMock = routes({ "/settlements": settlement });
    render(<SettlementPage session={client} onExpired={vi.fn()} />);

    const totals = await screen.findByRole("region", {
      name: "Totales del mes",
    });
    expect(within(totals).getByText("1.75 h")).toBeVisible();
    expect(within(totals).getByText("0.25 h")).toBeVisible();
    expect(screen.queryByLabelText("Empresa")).toBeNull();
    expect(screen.getByText("0.25 h excedente")).toBeVisible();
    expect(fetchMock.mock.calls[0][0]).toMatch(
      /\/api\/settlements\?month=\d{4}-\d{2}$/,
    );
  });
});

describe("Inicio con bolsas", () => {
  it("muestra Mi bolsa al cliente", async () => {
    routes({ "/bags": [bag()], "/dashboard": emptyDashboard });
    render(<HomePage session={client} onExpired={vi.fn()} />);
    const card = await screen.findByRole("region", {
      name: "Mi bolsa de horas",
    });
    expect(within(card).getByText(/Por agotarse/)).toBeVisible();
    expect(
      within(card).getByRole("link", { name: "Ver liquidación" }),
    ).toHaveAttribute("href", "#/liquidacion");
  });
});
