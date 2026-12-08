import { useEffect, useState } from 'react';
import AvailabilityEditor from '../components/AvailabilityEditor';
import Alert from '../components/Alert';
import { getDoctorAvailability, listDoctors, saveDoctorAvailability } from '../services/api';

export default function StaffSchedules() {
  const [doctors, setDoctors] = useState([]);
  const [uid, setUid] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    listDoctors().then(setDoctors).catch((err) => setError(err.message));
  }, []);

  return (
    <>
      <h1>Doctor schedules</h1>
      <p className="muted">Set or adjust a doctor’s weekly availability on their behalf.</p>
      <Alert>{error}</Alert>
      <section className="card card-narrow">
        <div className="field">
          <label htmlFor="doctor">Doctor</label>
          <select id="doctor" value={uid} onChange={(e) => setUid(e.target.value)}>
            <option value="">Select a doctor</option>
            {doctors.map((d) => <option key={d.uid} value={d.uid}>{d.fullName}</option>)}
          </select>
        </div>
      </section>
      {uid && (
        <AvailabilityEditor
          key={uid}
          deps={[uid]}
          load={() => getDoctorAvailability(uid)}
          save={(payload) => saveDoctorAvailability(uid, payload)}
        />
      )}
    </>
  );
}
