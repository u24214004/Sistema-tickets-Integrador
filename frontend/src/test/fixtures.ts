import type { DashboardData } from "../types";

export const emptyDashboard: DashboardData = {
  total: 0,
  byStatus: [
    { key: "ABIERTO", count: 0 },
    { key: "EN_PROCESO", count: 0 },
    { key: "EN_ESPERA", count: 0 },
    { key: "RESUELTO", count: 0 },
    { key: "CANCELADO", count: 0 },
    { key: "CERRADO", count: 0 },
  ],
  bySeverity: [
    { key: "CRITICA", count: 0 },
    { key: "ALTA", count: 0 },
    { key: "MEDIA", count: 0 },
    { key: "BAJA", count: 0 },
  ],
  createdPerDay: Array.from({ length: 14 }, (_, i) => ({
    date: `2026-11-${String(15 + i).padStart(2, "0")}`,
    count: 0,
  })),
  averageResolutionHours: null,
  resolvedMeasured: 0,
  assignedToMe: null,
  unassignedOpen: null,
  workload: [],
  openByCompany: [],
  recentActivity: [],
  minutesThisMonth: 0,
};
