import AvailabilityEditor from '../components/AvailabilityEditor';
import { getMyAvailability, saveMyAvailability } from '../services/api';

export default function DoctorSchedule() {
  return (
    <>
      <h1>My schedule</h1>
      <p className="muted">Set the days and hours you see patients. Patients can only book inside these times.</p>
      <AvailabilityEditor load={getMyAvailability} save={saveMyAvailability} />
    </>
  );
}
