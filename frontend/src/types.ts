export type Severity = "CRITICA" | "ALTA" | "MEDIA" | "BAJA";
export type TicketStatus =
  | "ABIERTO"
  | "EN_PROCESO"
  | "EN_ESPERA"
  | "RESUELTO"
  | "CANCELADO"
  | "CERRADO";
export interface User {
  id: number;
  name: string;
  email: string;
  role: "INTERNO" | "CLIENTE";
  companyId: number | null;
  companyName?: string | null;
}
export interface Session {
  token: string;
  expiresAt: string;
  user: User;
}
export interface Ticket {
  id: number;
  code: string;
  title: string;
  description: string;
  companyId: number;
  companyName: string;
  requesterName: string;
  severity: Severity;
  status: TicketStatus;
  createdAt: string;
  assigneeId: number | null;
  assigneeName: string | null;
  loggedMinutes: number;
  cancelledByName?: string | null;
  cancelledAt?: string | null;
  closedByName?: string | null;
  closedAt?: string | null;
}
export interface TimeEntry {
  id: number;
  ticketId: number;
  ticketCode: string;
  ticketTitle: string;
  consultantId: number;
  consultantName: string;
  workDate: string;
  minutes: number;
  description: string;
  billable: boolean;
  editable: boolean;
}
export interface TicketHours {
  entries: TimeEntry[];
  totalMinutes: number;
  billableMinutes: number;
}
export interface TicketEvent {
  id: number;
  action: "CREACION" | "CAMBIO_ESTADO" | "EDICION" | "ASIGNACION" | string;
  detail: string | null;
  actorName: string;
  occurredAt: string;
}
export interface TicketComment {
  id: number;
  body: string;
  internal: boolean;
  authorId: number;
  authorName: string;
  authorRole: "INTERNO" | "CLIENTE";
  createdAt: string;
}
export interface Agent {
  id: number;
  name: string;
}
export type AssigneeFilter = "" | "me" | "none";
export type Role = "INTERNO" | "CLIENTE";
export type BagStatus = "VIGENTE" | "PROGRAMADA" | "VENCIDA";
export const bagStatusLabels: Record<BagStatus, string> = {
  VIGENTE: "Vigente",
  PROGRAMADA: "Programada",
  VENCIDA: "Vencida",
};
export interface Bag {
  id: number;
  companyId: number;
  companyName: string;
  name: string;
  purchasedMinutes: number;
  consumedMinutes: number;
  remainingMinutes: number;
  overflowMinutes: number;
  usagePercent: number;
  startsOn: string;
  endsOn: string;
  status: BagStatus;
  notes: string | null;
}
export interface SettlementRow {
  entryId: number;
  workDate: string;
  ticketCode: string;
  ticketTitle: string;
  consultantName: string;
  description: string;
  minutes: number;
  billable: boolean;
  bagName: string | null;
  bagMinutes: number;
  overflowMinutes: number;
}
export interface Settlement {
  companyId: number;
  companyName: string;
  companyRuc: string;
  month: string;
  from: string;
  to: string;
  totals: {
    totalMinutes: number;
    billableMinutes: number;
    nonBillableMinutes: number;
    bagMinutes: number;
    overflowMinutes: number;
  };
  bags: Bag[];
  rows: SettlementRow[];
}
export interface CompanyAdmin {
  id: number;
  name: string;
  ruc: string;
  users: number;
  activeTickets: number;
}
export interface UserAdmin {
  id: number;
  name: string;
  email: string;
  role: Role;
  companyId: number | null;
  companyName: string | null;
  active: boolean;
  activeAssigned: number;
}
export const roleLabels: Record<Role, string> = {
  INTERNO: "Equipo interno",
  CLIENTE: "Cliente",
};
export interface DashboardCount {
  key: string;
  count: number;
}
export interface NamedCount {
  id: number | null;
  name: string;
  count: number;
}
export interface DashboardActivity {
  ticketId: number;
  ticketCode: string;
  ticketTitle: string;
  action: string;
  detail: string | null;
  actorName: string;
  occurredAt: string;
}
export interface DashboardData {
  total: number;
  byStatus: DashboardCount[];
  bySeverity: DashboardCount[];
  createdPerDay: { date: string; count: number }[];
  averageResolutionHours: number | null;
  resolvedMeasured: number;
  assignedToMe: number | null;
  unassignedOpen: number | null;
  workload: NamedCount[];
  openByCompany: NamedCount[];
  recentActivity: DashboardActivity[];
  minutesThisMonth: number;
}
export interface TicketPage {
  content: Ticket[];
  totalElements: number;
  totalPages: number;
  number: number;
}
export interface Summary {
  total: number;
  open: number;
  inProgress: number;
  resolved: number;
}
export interface Company {
  id: number;
  name: string;
}
export interface CreateTicket {
  title: string;
  description: string;
  severity: Severity;
  companyId?: number;
}
export interface UpdateTicket {
  title: string;
  description: string;
  severity: Severity;
  status: TicketStatus;
  companyId?: number;
}
export const severityLabels: Record<Severity, string> = {
  CRITICA: "Crítica",
  ALTA: "Alta",
  MEDIA: "Media",
  BAJA: "Baja",
};
export const statusLabels: Record<TicketStatus, string> = {
  ABIERTO: "Abierto",
  EN_PROCESO: "En proceso",
  EN_ESPERA: "En espera",
  RESUELTO: "Resuelto",
  CANCELADO: "Cancelado",
  CERRADO: "Cerrado",
};
/**
 * CANCELADO and CERRADO are final and only set through their own actions (cancel, and the
 * client's confirmation), never from the edit form.
 */
export const editableStatuses: TicketStatus[] = [
  "ABIERTO",
  "EN_PROCESO",
  "EN_ESPERA",
  "RESUELTO",
];
export const formatDate = (value: string) =>
  new Intl.DateTimeFormat("es-PE", {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone: "America/Lima",
  }).format(new Date(value));
