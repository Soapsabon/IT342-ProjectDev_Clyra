import AppointmentsView from '../components/AppointmentsView';
import { doctorAppointments } from '../services/api';

export default function DoctorAppointments() {
  return (
    <AppointmentsView
      title="Patient appointments"
      subtitle="Confirm new requests, mark visits as completed, or cancel when needed."
      role="DOCTOR"
      loader={doctorAppointments}
      emptyText="No appointments to show yet."
    />
  );
}
