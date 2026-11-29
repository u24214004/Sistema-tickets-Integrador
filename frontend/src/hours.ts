/** Hours as the team reads them: 90 → "1.5 h", 45 → "0.75 h", 0 → "0 h". */
export function formatHours(minutes: number): string {
  const hours = Math.round((minutes / 60) * 100) / 100;
  return `${hours.toLocaleString("es-PE", { maximumFractionDigits: 2 })} h`;
}

const limaDate = new Intl.DateTimeFormat("en-CA", {
  timeZone: "America/Lima",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

/** Today in Lima as YYYY-MM-DD, the same calendar the backend uses for its rules. */
export function limaToday(now = new Date()): string {
  return limaDate.format(now);
}

/** Only the current month accepts new or changed entries (the backend enforces it too). */
export function isOpenMonth(day: string, today = limaToday()): boolean {
  return day.slice(0, 7) === today.slice(0, 7) && day <= today;
}

export function addDays(day: string, amount: number): string {
  const date = new Date(`${day}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + amount);
  return date.toISOString().slice(0, 10);
}

/** Monday of the week that contains the day. */
export function weekStart(day: string): string {
  const weekday = new Date(`${day}T00:00:00Z`).getUTCDay(); // 0 = Sunday
  return addDays(day, weekday === 0 ? -6 : 1 - weekday);
}

const dayLabel = new Intl.DateTimeFormat("es-PE", {
  weekday: "short",
  day: "numeric",
  month: "short",
  timeZone: "UTC",
});

export function formatDay(day: string): string {
  return dayLabel.format(new Date(`${day}T00:00:00Z`));
}
