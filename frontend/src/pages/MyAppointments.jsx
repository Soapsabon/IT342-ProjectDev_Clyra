import { useLocation } from 'react-router-dom';
import AppointmentsView from '../components/AppointmentsView';
import Alert from '../components/Alert';
import { myAppointments } from '../services/api';

export default function MyAppointments() {
  const { state } = useLocation();
  return (
    <>
      {state?.booked && <Alert type="success">Your appointment was booked. It is pending until the doctor confirms it.</Alert>}
      <AppointmentsView
        title="My appointments"
        subtitle="Your upcoming and past visits. You can reschedule or cancel upcoming ones."
        role="PATIENT"
        loader={myAppointments}
        emptyText="You have no appointments here yet. Use “Book Appointment” to schedule one."
      />
    </>
  );
}
