import { useEffect, useState } from 'react';
import { DAYS, dayLabel } from '../utils/dates';
import Alert from './Alert';

const SLOT_OPTIONS = [15, 30, 45, 60];

/** Weekly availability editor. `load()` and `save(payload)` are provided by the page (doctor or staff). */
export default function AvailabilityEditor({ load, save, deps = [] }) {
  const [slotMinutes, setSlotMinutes] = useState(30);
  const [days, setDays] = useState({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    setNotice('');
    load()
      .then((data) => {
        if (cancelled) return;
        setSlotMinutes(data.slotMinutes);
        setDays(Object.fromEntries(DAYS.map((d) => [d, (data.days[d] || []).map((r) => ({ ...r }))])));
      })
      .catch((err) => { if (!cancelled) setError(err.message); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  const setRange = (day, index, field, value) => {
    setNotice('');
    setDays((d) => ({ ...d, [day]: d[day].map((r, i) => (i === index ? { ...r, [field]: value } : r)) }));
  };
  const addRange = (day) => {
    setNotice('');
    setDays((d) => ({ ...d, [day]: [...d[day], { start: '09:00', end: '12:00' }] }));
  };
  const removeRange = (day, index) => {
    setNotice('');
    setDays((d) => ({ ...d, [day]: d[day].filter((_, i) => i !== index) }));
  };

  const submit = async (e) => {
    e.preventDefault();
    setError('');
    setNotice('');
    for (const day of DAYS) {
      for (const r of days[day] || []) {
        if (!r.start || !r.end) return setError(`${dayLabel(day)}: fill in every start and end time.`);
        if (r.start >= r.end) return setError(`${dayLabel(day)}: a range must end after it starts.`);
      }
    }
    setSaving(true);
    try {
      const saved = await save({ slotMinutes: Number(slotMinutes), days });
      setSlotMinutes(saved.slotMinutes);
      setDays(Object.fromEntries(DAYS.map((d) => [d, (saved.days[d] || []).map((r) => ({ ...r }))])));
      setNotice('Availability saved. Patients can now book these times.');
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <p className="muted"><span className="spinner spinner-sm" /> Loading availability…</p>;

  return (
    <form onSubmit={submit} noValidate>
      <Alert>{error}</Alert>
      <Alert type="success">{notice}</Alert>

      <section className="card">
        <div className="field card-narrow">
          <label htmlFor="slotMinutes">Appointment length</label>
          <select id="slotMinutes" value={slotMinutes} onChange={(e) => { setSlotMinutes(e.target.value); setNotice(''); }} disabled={saving}>
            {SLOT_OPTIONS.map((m) => <option key={m} value={m}>{m} minutes</option>)}
          </select>
        </div>
      </section>

      {DAYS.map((day) => (
        <section key={day} className="card day-card">
          <div className="day-head">
            <h2>{dayLabel(day)}</h2>
            <button type="button" className="btn btn-outline btn-sm" onClick={() => addRange(day)} disabled={saving || days[day]?.length >= 6}>
              + Add time range
            </button>
          </div>
          {(days[day] || []).length === 0 ? (
            <p className="muted small">Not available</p>
          ) : (
            days[day].map((r, i) => (
              <div className="range-row" key={`${day}-${i}`}>
                <input type="time" aria-label={`${dayLabel(day)} start ${i + 1}`} value={r.start}
                  onChange={(e) => setRange(day, i, 'start', e.target.value)} disabled={saving} />
                <span>to</span>
                <input type="time" aria-label={`${dayLabel(day)} end ${i + 1}`} value={r.end}
                  onChange={(e) => setRange(day, i, 'end', e.target.value)} disabled={saving} />
                <button type="button" className="btn btn-outline btn-sm" onClick={() => removeRange(day, i)} disabled={saving}>Remove</button>
              </div>
            ))
          )}
        </section>
      ))}

      <button className="btn btn-primary" type="submit" disabled={saving}>
        {saving ? (<><span className="spinner spinner-sm" /> Saving…</>) : 'Save availability'}
      </button>
    </form>
  );
}
