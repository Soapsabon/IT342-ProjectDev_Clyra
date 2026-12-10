import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { myAppointments } from '../services/api';
import { formatDay, formatTime, startsInFuture } from '../utils/dates';
import Welcome from '../components/Welcome';
import AccountInfo from '../components/AccountInfo';
import Alert from '../components/Alert';

export default function PatientDashboard() {
  const { profile } = useAuth();
  const [items, setItems] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    myAppointments().then(setItems).catch((err) => setError(err.message));
  }, []);

  const upcoming = (items || []).filter((a) => (a.status === 'PENDING' || a.status === 'CONFIRMED') && startsInFuture(a.date, a.startTime));
  const next = upcoming[0];
  const count = (s) => (items ? items.filter((a) => a.status === s).length : '…');

  return (
    <>
      <Welcome profile={profile} subtitle="This is your patient dashboard." />
      <Alert>{error}</Alert>
      <div className="stats">
        <div className="stat"><span>Upcoming</span><strong>{items ? upcoming.length : '…'}</strong></div>
        <div className="stat"><span>Pending</span><strong>{count('PENDING')}</strong></div>
        <div className="stat"><span>Completed</span><strong>{count('COMPLETED')}</strong></div>
        <div className="stat"><span>Cancelled</span><strong>{count('CANCELLED')}</strong></div>
      </div>
      <div className="grid">
        <section className="card">
          <h2>Dashboard overview</h2>
          <ul className="overview-list">
            <li><span>Account status</span><strong>{profile.isActive ? 'Active' : 'Inactive'}</strong></li>
            <li>
              <span>Next appointment</span>
              <strong>{next ? `${next.doctorName} · ${formatDay(next.date)}, ${formatTime(next.startTime)}` : 'None scheduled'}</strong>
            </li>
            <li><span>Book a visit</span><Link to="/patient/book">Book appointment</Link></li>
            <li><span>Your visits</span><Link to="/patient/appointments">My appointments</Link></li>
          </ul>
        </section>
        <AccountInfo profile={profile} />
      </div>
    </>
  );
}
