import { useEffect, useState } from 'react';
import { fetchSlots } from '../services/api';
import { formatTime } from '../utils/dates';
import Alert from './Alert';

/** Shows the doctor's real slots for a date (from the backend) and lets the user pick a free one. */
export default function SlotPicker({ doctorUid, date, selected, onSelect, refreshKey = 0 }) {
  const [slots, setSlots] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!doctorUid || !date) {
      setSlots([]);
      return undefined;
    }
    let cancelled = false;
    setLoading(true);
    setError('');
    fetchSlots(doctorUid, date)
      .then((data) => { if (!cancelled) setSlots(data); })
      .catch((err) => { if (!cancelled) { setSlots([]); setError(err.message); } })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [doctorUid, date, refreshKey]);

  if (!doctorUid || !date) return <p className="muted">Choose a doctor and a date to see available times.</p>;
  if (loading) return <p className="muted"><span className="spinner spinner-sm" /> Loading available times…</p>;
  if (error) return <Alert>{error}</Alert>;
  if (slots.length === 0) return <p className="muted">The doctor has no availability on this day. Try another date.</p>;
  if (slots.every((s) => !s.available)) return <p className="muted">All times on this day are taken. Try another date.</p>;

  return (
    <div className="slot-grid" role="listbox" aria-label="Available times">
      {slots.map((s) => (
        <button
          key={s.startTime}
          type="button"
          role="option"
          aria-selected={selected === s.startTime}
          className={`slot ${selected === s.startTime ? 'slot-selected' : ''}`}
          disabled={!s.available}
          onClick={() => onSelect(s.startTime)}
          title={s.available ? 'Available' : 'Taken'}
        >
          {formatTime(s.startTime)}
        </button>
      ))}
    </div>
  );
}
