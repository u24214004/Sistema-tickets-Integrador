import { render, screen } from "@testing-library/react";
import { describe, it, expect, vi } from "vitest";
import TicketTimeline, { describeEvent } from "../components/TicketTimeline";
import type { Ticket, TicketEvent } from "../types";

const ticket: Ticket = {
  id: 9,
  code: "TC-2026-00009",
  title: "Error al guardar pedido",
  description: "No se registra la operación en SAP.",
  companyId: 1,
  companyName: "Andina",
  requesterName: "Cliente Demo",
  assigneeId: 5,
  assigneeName: "Lucía Ramos",
  loggedMinutes: 0,
  severity: "ALTA",
  status: "EN_PROCESO",
  createdAt: "2026-10-13T15:00:00Z",
};

const event = (action: string, detail: string | null, id = 1): TicketEvent => ({
  id,
  action,
  detail,
  actorName: "Equipo TechConsulting",
  occurredAt: "2026-10-13T15:00:00Z",
});

describe("Historial del ticket", () => {
  it("describe cada tipo de evento en lenguaje natural", () => {
    expect(describeEvent(event("CREACION", null))).toBe("Creó el ticket");
    expect(describeEvent(event("CAMBIO_ESTADO", "ABIERTO -> EN_PROCESO"))).toBe(
      "Cambió el estado de Abierto a En proceso",
    );
    expect(describeEvent(event("EDICION", "asunto, descripcion"))).toBe(
      "Editó asunto, descripción",
    );
    expect(describeEvent(event("ASIGNACION", "Lucía Ramos"))).toBe(
      "Asignó a Lucía Ramos",
    );
    expect(describeEvent(event("ASIGNACION", "Sin asignar"))).toBe(
      "Quitó el responsable",
    );
  });

  it("muestra los eventos del ticket en orden con autor", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => [
        event("CREACION", null, 1),
        event("ASIGNACION", "Lucía Ramos", 2),
        event("CAMBIO_ESTADO", "ABIERTO -> EN_PROCESO", 3),
      ],
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <TicketTimeline ticket={ticket} token="demo-token" onExpired={vi.fn()} />,
    );

    const items = await screen.findAllByRole("listitem");
    expect(
      items.map((li) => li.querySelector(".timeline-text")?.textContent),
    ).toEqual([
      "Creó el ticket",
      "Asignó a Lucía Ramos",
      "Cambió el estado de Abierto a En proceso",
    ]);
    expect(items[0]).toHaveTextContent("Equipo TechConsulting");
    expect(fetchMock.mock.calls[0][0]).toMatch(/\/tickets\/9\/events$/);
  });
});
