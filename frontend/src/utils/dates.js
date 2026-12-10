// All "today / now" logic uses the clinic's time zone, matching the backend (default Asia/Manila).
const ZONE = import.meta.env.VITE_CLINIC_ZONE || 'Asia/Manila';

export const MAX_DAYS_AHEAD = 60;

function parts(date) {
  const fmt = new Intl.DateTimeFormat('en-GB', {
    timeZone: ZONE, year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  });
  const p = Object.fromEntries(fmt.formatToParts(date).map((x) => [x.type, x.value]));
  return { date: `${p.year}-${p.month}-${p.day}`, time: `${p.hour}:${p.minute}` };
}

export const clinicNow = () => parts(new Date());
export const todayISO = () => clinicNow().date;

export function addDaysISO(iso, days) {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** True when the appointment start is still in the future (clinic time). */
export function startsInFuture(dateISO, startTime) {
  const now = clinicNow();
  return dateISO > now.date || (dateISO === now.date && startTime > now.time);
}

export function formatDay(dateISO) {
  if (!dateISO) return '—';
  return new Date(`${dateISO}T00:00:00Z`).toLocaleDateString(undefined, {
    weekday: 'short', year: 'numeric', month: 'short', day: 'numeric', timeZone: 'UTC',
  });
}

export function formatTime(hhmm) {
  if (!hhmm) return '';
  const [h, m] = hhmm.split(':').map(Number);
  const suffix = h >= 12 ? 'PM' : 'AM';
  return `${((h + 11) % 12) + 1}:${String(m).padStart(2, '0')} ${suffix}`;
}

export const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
export const dayLabel = (d) => d.charAt(0) + d.slice(1).toLowerCase();
