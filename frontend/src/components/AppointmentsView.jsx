import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  cancelAppointment, rescheduleAppointment, setAppointmentStatus,
} from '../services/api';
import { MAX_DAYS_AHEAD, addDaysISO, formatDay, formatTime, startsInFuture, todayISO } from '../utils/dates';
import Alert from './Alert';
import SlotPicker from './SlotPicker';
import StatusBadge from './StatusBadge';

const FILTERS = [
  ['ALL', 'All'], ['PENDING', 'Pending'], ['CONFIRMED', 'Confirmed'],
    ['COMPLETED', 'Completed'], ['DECLINED', 'Declined'], ['CANCELLED', 'Cancelled'],
];

function ReschedulePanel({ appt, onDone, onClose }) {
  const [date, setDate] = useState('');
  const [time, setTime] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [refreshKey, setRefreshKey] = useState(0);

  const submit = async () => {
    setSaving(true);
    setError('');
    try {
      const updated = await rescheduleAppointment(appt.id, { date, startTime: time });
      onDone(updated);
    } catch (err) {
      setError(err.message);
      if (err.status === 409) { setTime(''); setRefreshKey((k) => k + 1); }
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="reschedule">
      <h3>Choose a new time with {appt.doctorName}</h3>
      <Alert>{error}</Alert>
      <div className="field">
        <label htmlFor={`rd-${appt.id}`}>New date</label>
        <input id={`rd-${appt.id}`} type="date" value={date} min={todayISO()} max={addDaysISO(todayISO(), MAX_DAYS_AHEAD)}
          onChange={(e) => { setDate(e.target.value); setTime(''); }} />
      </div>
      <SlotPicker doctorUid={appt.doctorUid} date={date} selected={time} onSelect={setTime} refreshKey={refreshKey} />
      <div className="row-actions">
        <button className="btn btn-primary btn-sm" disabled={!date || !time || saving} onClick={submit}>
          {saving ? 'Saving…' : 'Confirm new time'}
        </button>
        <button className="btn btn-outline btn-sm" onClick={onClose} disabled={saving}>Close</button>
      </div>
      <p className="muted small">After rescheduling, the appointment returns to “Pending” until the doctor confirms it.</p>
    </div>
  );
}

/**
 * One list for all roles. What the buttons do is decided by `role`, and the backend
 * re-checks every action (ownership + role), so hiding a button is only a convenience.
 */
export default function AppointmentsView({ title, subtitle, role, loader, emptyText }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [filter, setFilter] = useState('ALL');
  const [busyId, setBusyId] = useState(null);
  const [reschedulingId, setReschedulingId] = useState(null);

  const load = useCallback(async () => {
    try {
      setItems(await loader());
      setError('');
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }, [loader]);

  useEffect(() => { load(); }, [load]);

  const replace = (updated) => setItems((list) => list.map((a) => (a.id === updated.id ? updated : a)));

  const run = async (a, action, message) => {
    setBusyId(a.id);
    setError('');
    setNotice('');
    try {
      replace(await action());
      setNotice(message);
    } catch (err) {
      setError(err.message);
      load(); // the data may have changed (e.g. another user acted), so refresh
    } finally {
      setBusyId(null);
    }
  };

  const onCancel = (a) => {
    if (!window.confirm(`Cancel the appointment on ${formatDay(a.date)} at ${formatTime(a.startTime)}?`)) return;
    run(a, () => cancelAppointment(a.id), 'The appointment was cancelled.');
  };

  const onDecline = (a) => {
    const reason = window.prompt('Reason for declining (optional):', '');
    if (reason === null) return; // the staff member pressed Cancel
    run(a, () => setAppointmentStatus(a.id, 'DECLINED', reason), 'The request was declined.');
  };

  const visible = useMemo(
    () => items.filter((a) => filter === 'ALL' || a.status === filter),
    [items, filter],
  );

  return (
    <>
      <h1>{title}</h1>
      <p className="muted">{subtitle}</p>
      <Alert>{error}</Alert>
      <Alert type="success">{notice}</Alert>

      <div className="filters" role="tablist" aria-label="Filter by status">
        {FILTERS.map(([value, label]) => (
          <button key={value} className={`chip ${filter === value ? 'chip-on' : ''}`} onClick={() => setFilter(value)}>
            {label}
            {value !== 'ALL' && <span className="chip-count">{items.filter((a) => a.status === value).length}</span>}
          </button>
        ))}
      </div>

      {loading ? (
        <p className="muted"><span className="spinner spinner-sm" /> Loading appointments…</p>
      ) : visible.length === 0 ? (
        <section className="card"><p className="muted">{emptyText}</p></section>
      ) : (
        visible.map((a) => {
          const active = a.status === 'PENDING' || a.status === 'CONFIRMED';
          const future = startsInFuture(a.date, a.startTime);
          const busy = busyId === a.id;
          return (
            <section key={a.id} className="card appt">
              <div className="appt-head">
                <div>
                  <strong>{formatDay(a.date)}</strong>
                  <span className="appt-time">{formatTime(a.startTime)} – {formatTime(a.endTime)}</span>
                </div>
                <StatusBadge status={a.status} />
              </div>
              <dl className="appt-meta">
                {role !== 'DOCTOR' && <div><dt>Doctor</dt><dd>{a.doctorName}</dd></div>}
                {role !== 'PATIENT' && (
                  <div><dt>Patient</dt><dd>{a.patientName}{a.patientPhone ? ` · ${a.patientPhone}` : ''}</dd></div>
                )}
                                <div><dt>Reason</dt><dd>{a.reason || '—'}</dd></div>
                {a.status === 'DECLINED' && a.declineReason && (
                  <div><dt>Decline reason</dt><dd>{a.declineReason}</dd></div>
                )}
                {a.status === 'CANCELLED' && a.cancelledBy && (
                  <div><dt>Cancelled by</dt><dd>{a.cancelledBy.charAt(0) + a.cancelledBy.slice(1).toLowerCase()}</dd></div>
                )}
              </dl>

              <div className="row-actions">
                {role === 'PATIENT' && active && future && (
                  <>
                    <button className="btn btn-outline btn-sm" disabled={busy}
                      onClick={() => setReschedulingId(reschedulingId === a.id ? null : a.id)}>Reschedule</button>
                    <button className="btn btn-danger btn-sm" disabled={busy} onClick={() => onCancel(a)}>Cancel</button>
                  </>
                )}
                {role !== 'PATIENT' && a.status === 'PENDING' && (
                  <button className="btn btn-primary btn-sm" disabled={busy}
                    onClick={() => run(a, () => setAppointmentStatus(a.id, 'CONFIRMED'), 'Appointment confirmed.')}>
                                       Confirm
                  </button>
                )}
                {role !== 'PATIENT' && a.status === 'PENDING' && (
                  <button className="btn btn-danger btn-sm" disabled={busy} onClick={() => onDecline(a)}>
                    Decline
                  </button>
                )}
                {role !== 'PATIENT' && a.status === 'CONFIRMED' && a.date <= todayISO() && (
                  <button className="btn btn-primary btn-sm" disabled={busy}
                    onClick={() => run(a, () => setAppointmentStatus(a.id, 'COMPLETED'), 'Appointment marked as completed.')}>
                    Mark completed
                  </button>
                )}
                {role !== 'PATIENT' && active && (
                  <button className="btn btn-danger btn-sm" disabled={busy} onClick={() => onCancel(a)}>Cancel</button>
                )}
              </div>

              {reschedulingId === a.id && (
                <ReschedulePanel
                  appt={a}
                  onClose={() => setReschedulingId(null)}
                  onDone={(updated) => { replace(updated); setReschedulingId(null); setNotice('Appointment rescheduled. Waiting for the doctor to confirm.'); }}
                />
              )}
            </section>
          );
        })
      )}
    </>
  );
}
