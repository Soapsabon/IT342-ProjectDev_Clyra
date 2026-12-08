const LABEL = { PENDING: 'Pending', CONFIRMED: 'Confirmed', COMPLETED: 'Completed', CANCELLED: 'Cancelled' };

export default function StatusBadge({ status }) {
  return <span className={`appt-status appt-${(status || '').toLowerCase()}`}>{LABEL[status] || status}</span>;
}
