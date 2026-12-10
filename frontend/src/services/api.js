import { auth } from '../firebase/config';

const BASE_URL = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '');

export const SESSION_EXPIRED_EVENT = 'clyra:session-expired';
const SESSION_EXPIRED_MESSAGE = 'Your session has expired. Please sign in again.';

export class ApiError extends Error {
  constructor(status, message, fieldErrors) {
    super(message);
    this.status = status;
    this.fieldErrors = fieldErrors || null;
  }
}

async function request(path, { method = 'GET', body, authenticated = true } = {}) {
  const headers = { 'Content-Type': 'application/json' };

  if (authenticated) {
    const user = auth.currentUser;
    if (!user) throw new ApiError(401, 'You are not signed in.');
    try {
      headers.Authorization = `Bearer ${await user.getIdToken()}`;
    } catch {
      // Firebase could not refresh the token (expired or revoked session).
      window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
      throw new ApiError(401, SESSION_EXPIRED_MESSAGE);
    }
  }

  let response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, 'Cannot reach the Clyra server. Check that the backend is running.');
  }

  if (response.status === 204) return null;

  let data = null;
  try {
    data = await response.json();
  } catch {
    /* empty or non-JSON body */
  }

  if (!response.ok) {
    if (response.status === 401 && authenticated) {
      window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
      throw new ApiError(401, SESSION_EXPIRED_MESSAGE);
    }
    throw new ApiError(
      response.status,
      data?.message || `Request failed (${response.status}).`,
      data?.fieldErrors,
    );
  }
  return data;
}

// --- public
export const registerPatient = (payload) =>
  request('/api/auth/register', { method: 'POST', body: payload, authenticated: false });

// --- authenticated
export const fetchMe = () => request('/api/users/me');
export const updateProfile = (payload) => request('/api/users/me', { method: 'PATCH', body: payload });
export const changePassword = (payload) =>
  request('/api/users/me/password', { method: 'POST', body: payload });
export const serverLogout = () => request('/api/auth/logout', { method: 'POST' });

// --- staff only (the backend enforces this; the UI merely hides it)
export const listUsers = () => request('/api/admin/users');
export const createUser = (payload) => request('/api/admin/users', { method: 'POST', body: payload });
export const changeUserRole = (uid, role) =>
  request(`/api/admin/users/${encodeURIComponent(uid)}/role`, { method: 'PATCH', body: { role } });
export const changeUserStatus = (uid, active) =>
  request(`/api/admin/users/${encodeURIComponent(uid)}/status`, { method: 'PATCH', body: { active } });


// ===================== Increment 3: scheduling =====================
// --- any signed-in user
export const listDoctors = () => request('/api/doctors');
export const fetchSlots = (doctorUid, date) =>
  request(`/api/doctors/${encodeURIComponent(doctorUid)}/slots?date=${encodeURIComponent(date)}`);
export const cancelAppointment = (id) =>
  request(`/api/appointments/${encodeURIComponent(id)}/cancel`, { method: 'PATCH' });

// --- patient
export const bookAppointment = (payload) => request('/api/appointments', { method: 'POST', body: payload });
export const myAppointments = () => request('/api/appointments/my');
export const rescheduleAppointment = (id, payload) =>
  request(`/api/appointments/${encodeURIComponent(id)}/reschedule`, { method: 'PATCH', body: payload });

// --- doctor / staff
export const setAppointmentStatus = (id, status, reason) =>
  request(`/api/appointments/${encodeURIComponent(id)}/status`, { method: 'PATCH', body: { status, reason } });
export const doctorAppointments = () => request('/api/doctor/appointments');
export const getMyAvailability = () => request('/api/doctor/availability');
export const saveMyAvailability = (payload) => request('/api/doctor/availability', { method: 'PUT', body: payload });

// --- staff
export const allAppointments = () => request('/api/admin/appointments');
export const getDoctorAvailability = (uid) => request(`/api/admin/availability/${encodeURIComponent(uid)}`);
export const saveDoctorAvailability = (uid, payload) =>
  request(`/api/admin/availability/${encodeURIComponent(uid)}`, { method: 'PUT', body: payload });