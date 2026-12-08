import AppointmentsView from '../components/AppointmentsView';
import { allAppointments } from '../services/api';

export default function StaffAppointments() {
  return (
    <AppointmentsView
      title="All appointments"
      subtitle="Every appointment in the clinic. Staff can confirm, complete or cancel any of them."
      role="STAFF"
      loader={allAppointments}
      emptyText="No appointments to show yet."
    />
  );
}
