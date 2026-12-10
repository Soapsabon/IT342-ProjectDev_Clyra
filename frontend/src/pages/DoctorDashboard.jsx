import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { doctorAppointments } from '../services/api';
import { todayISO } from '../utils/dates';
import Welcome from '../components/Welcome';
import AccountInfo from '../components/AccountInfo';
import Alert from '../components/Alert';

export default function DoctorDashboard() {
  const { profile } = useAuth();
  const [items, setItems] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    doctorAppointments().then(setItems).catch((err) => setError(err.message));
  }, []);

  const today = todayISO();
  const active = (a) => a.status === 'PENDING' || a.status === 'CONFIRMED';
  const todays = (items || []).filter((a) => a.date === today && active(a));
  const pending = (items || []).filter((a) => a.status === 'PENDING');
  const upcoming = (items || []).filter((a) => a.date >= today && active(a));

  return (
    <>
      <Welcome profile={profile} subtitle="This is your doctor dashboard." />
      <Alert>{error}</Alert>
      <div className="stats">
        <div className="stat"><span>Today</span><strong>{items ? todays.length : '…'}</strong></div>
        <div className="stat"><span>Awaiting confirmation</span><strong>{items ? pending.length : '…'}</strong></div>
        <div className="stat"><span>Upcoming</span><strong>{items ? upcoming.length : '…'}</strong></div>
        <div className="stat"><span>Completed</span><strong>{items ? items.filter((a) => a.status === 'COMPLETED').length : '…'}</strong></div>
      </div>
      <div className="grid">
        <section className="card">
          <h2>Dashboard overview</h2>
          <ul className="overview-list">
            <li><span>Account status</span><strong>{profile.isActive ? 'Active' : 'Inactive'}</strong></li>
            <li><span>Weekly availability</span><Link to="/doctor/schedule">Manage my schedule</Link></li>
            <li><span>Patient appointments</span><Link to="/doctor/appointments">View appointments</Link></li>
          </ul>
        </section>
        <AccountInfo profile={profile} />
      </div>
    </>
  );
}
