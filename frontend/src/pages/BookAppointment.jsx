import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { bookAppointment, listDoctors } from '../services/api';
import { MAX_DAYS_AHEAD, addDaysISO, formatDay, formatTime, todayISO } from '../utils/dates';
import Alert from '../components/Alert';
import Field from '../components/Field';
import SlotPicker from '../components/SlotPicker';

export default function BookAppointment() {
  const navigate = useNavigate();
  const [doctors, setDoctors] = useState([]);
  const [loadingDoctors, setLoadingDoctors] = useState(true);
  const [doctorUid, setDoctorUid] = useState('');
  const [date, setDate] = useState('');
  const [time, setTime] = useState('');
  const [reason, setReason] = useState('');
  const [errors, setErrors] = useState({});
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [refreshKey, setRefreshKey] = useState(0);

  useEffect(() => {
    listDoctors()
      .then(setDoctors)
      .catch((err) => setError(err.message))
      .finally(() => setLoadingDoctors(false));
  }, []);

  const doctor = doctors.find((d) => d.uid === doctorUid);

  const submit = async (e) => {
    e.preventDefault();
    setError('');
    const found = {};
    if (!doctorUid) found.doctor = 'Choose a doctor.';
    if (!date) found.date = 'Choose a date.';
    if (!time) found.time = 'Choose a time slot.';
    if (reason.trim().length < 3) found.reason = 'Please describe the reason for your visit (at least 3 characters).';
    setErrors(found);
    if (Object.keys(found).length) return;

    setSaving(true);
    try {
      await bookAppointment({ doctorUid, date, startTime: time, reason: reason.trim() });
      navigate('/patient/appointments', { replace: true, state: { booked: true } });
    } catch (err) {
      setErrors(err.fieldErrors || {});
      setError(err.message);
      if (err.status === 409) { setTime(''); setRefreshKey((k) => k + 1); } // slot was taken: reload the grid
      setSaving(false);
    }
  };

  return (
    <>
      <h1>Book an appointment</h1>
      <p className="muted">Pick a doctor, a date and one of the doctor’s open times.</p>
      <Alert>{error}</Alert>

      <form onSubmit={submit} noValidate>
        <section className="card">
          <h2>1. Doctor and date</h2>
          <div className="two-col">
            <Field id="doctor" label="Doctor" error={errors.doctor}>
              <select id="doctor" value={doctorUid} disabled={loadingDoctors || saving}
                onChange={(e) => { setDoctorUid(e.target.value); setTime(''); }}>
                <option value="">{loadingDoctors ? 'Loading doctors…' : 'Select a doctor'}</option>
                {doctors.map((d) => <option key={d.uid} value={d.uid}>{d.fullName}</option>)}
              </select>
            </Field>
            <Field id="date" label="Date" error={errors.date} hint={`Up to ${MAX_DAYS_AHEAD} days ahead`}>
              <input id="date" type="date" value={date} min={todayISO()} max={addDaysISO(todayISO(), MAX_DAYS_AHEAD)}
                disabled={saving} onChange={(e) => { setDate(e.target.value); setTime(''); }} />
            </Field>
          </div>
          {!loadingDoctors && doctors.length === 0 && (
            <p className="muted">No doctors are available yet. Please ask the clinic staff to add a doctor.</p>
          )}
        </section>

        <section className="card">
          <h2>2. Available times</h2>
          <SlotPicker doctorUid={doctorUid} date={date} selected={time} onSelect={setTime} refreshKey={refreshKey} />
          {errors.time && <p className="field-msg error-text" role="alert">{errors.time}</p>}
        </section>

        <section className="card">
          <h2>3. Reason for visit</h2>
          <Field id="reason" label="Reason" error={errors.reason}>
            <textarea id="reason" rows="3" maxLength={300} value={reason} disabled={saving}
              onChange={(e) => setReason(e.target.value)} placeholder="e.g. Fever and cough for 3 days" />
          </Field>
          {doctor && date && time && (
            <p className="summary">
              Booking <strong>{doctor.fullName}</strong> on <strong>{formatDay(date)}</strong> at <strong>{formatTime(time)}</strong>.
            </p>
          )}
          <button className="btn btn-primary" type="submit" disabled={saving}>
            {saving ? (<><span className="spinner spinner-sm" /> Booking…</>) : 'Book appointment'}
          </button>
        </section>
      </form>
    </>
  );
}
