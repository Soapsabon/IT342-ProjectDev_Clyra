# Clyra – Clinic Appointment Management System

**Project Increment 1: User Accounts and Authentication**

Clyra is a web-based platform for clinic appointment scheduling. This increment implements only
patient registration, login/logout, role-based dashboards and the security around them.
Appointment booking, doctor availability, SMS notifications and Google Calendar are **future increments**.

| Layer | Technology |
|---|---|
| Frontend | React (Vite), JavaScript, React Router, Firebase JS SDK |
| Backend | Java 21, Spring Boot 3, Spring Security, Maven, Firebase Admin SDK |
| Auth + Database | Firebase Authentication, Cloud Firestore |

## How it works

```
Browser (React) ──sign in──▶ Firebase Authentication  (checks the password, returns an ID token)
      │
      └─ Authorization: Bearer <ID token> ─▶ Spring Boot API
                                               1. verifies the token with the Firebase Admin SDK
                                               2. reads users/{uid} in Firestore  (the TRUSTED role)
                                               3. allows / rejects (401 / 403) by role
```

* **Registration** (`POST /api/auth/register`) is done by the backend: it creates the Firebase Auth user and the
  Firestore profile and **always assigns `PATIENT`**. The request has no role field, so nobody can self-assign Doctor/Staff.
* **Roles** live only in Firestore `users/{uid}`. `firestore.rules` blocks every client-side write, so a patient
  cannot edit their own role. Only the backend (Admin SDK) writes.
* **Doctors and staff** are provisioned by a STAFF user (Staff Dashboard → User Management).
* **Logout** calls `POST /api/auth/logout` (revokes the user's refresh tokens on the server), then signs out of Firebase
  and clears the app state. Because the backend verifies tokens with revocation checking, old tokens stop working.

### API

| Method & path | Who | Purpose |
|---|---|---|
| `POST /api/auth/register` | public | Create a patient account |
| `POST /api/auth/logout` | any signed-in user | Revoke sessions on the server |
| `GET /api/users/me` | any signed-in, active user | Own profile + trusted role |
| `GET /api/doctor/me` | DOCTOR only | Doctor's own profile |
| `GET /api/admin/users` | STAFF only | List accounts |
| `POST /api/admin/users` | STAFF only | Create a Doctor/Staff/Patient account |
| `PATCH /api/admin/users/{uid}/role` | STAFF only | Change a role (not your own) |
| `PATCH /api/admin/users/{uid}/status` | STAFF only | Activate / deactivate (not yourself) |

Missing/invalid token → **401**. Valid token but wrong role, no profile, or deactivated account → **403**.

> I did not add `POST /api/auth/login`: Firebase alone authenticates credentials, and `GET /api/users/me` already
> returns the profile/role after sign-in, so a login endpoint would be redundant.

## Project structure

```
clyra/
├── frontend/                       React app
│   ├── src/{components,pages,layouts,services,contexts,routes,firebase,styles,utils}
│   ├── .env.example
│   └── package.json
├── backend/                        Spring Boot app
│   ├── src/main/java/edu/cit/clyra/{config,controller,service,security,model,dto,exception}
│   ├── src/test/java/edu/cit/clyra/SecurityIntegrationTest.java
│   ├── src/main/resources/application.properties
│   ├── .env.example
│   └── pom.xml
├── firestore.rules                 Firestore security rules
├── firebase.json
├── .gitignore
└── README.md
```

## Setup (step by step, VS Code)

### 0. Install prerequisites
* [Node.js 20+](https://nodejs.org), [JDK 21](https://adoptium.net) and [Maven 3.9+](https://maven.apache.org/download.cgi) (or use the Maven bundled with the VS Code "Extension Pack for Java")
* [Git](https://git-scm.com)

Check in a terminal: `node -v`, `java -version`, `mvn -v`.

### 1. Create the Firebase project
1. Go to <https://console.firebase.google.com> → **Add project** → name it (e.g. `clyra`).
2. **Build → Authentication → Get started → Sign-in method → Email/Password → Enable → Save.**
3. **Build → Firestore Database → Create database** → choose a location → start in **production mode**.
4. **Firestore → Rules** tab → paste the contents of `firestore.rules` → **Publish**.
   (Or with the Firebase CLI: `npm i -g firebase-tools`, `firebase login`, `firebase deploy --only firestore:rules`.)
5. You do **not** have to create the `users` collection by hand; the backend creates it with the first account.

### 2. Get the frontend config (public web config)
1. **Project settings (gear icon) → General → Your apps → Web (`</>`)** → register an app named `clyra-web`.
2. Copy the `firebaseConfig` values.
3. Create `frontend/.env` from `frontend/.env.example` and paste the values:

```
VITE_FIREBASE_API_KEY=...
VITE_FIREBASE_AUTH_DOMAIN=...
VITE_FIREBASE_PROJECT_ID=...
VITE_FIREBASE_STORAGE_BUCKET=...
VITE_FIREBASE_MESSAGING_SENDER_ID=...
VITE_FIREBASE_APP_ID=...
VITE_API_BASE_URL=http://localhost:8080
```

### 3. Get the backend service account (SECRET)
1. **Project settings → Service accounts → Generate new private key** → a `.json` file downloads.
2. Move it **outside the repository** (e.g. `C:/Users/you/secrets/clyra-service-account.json`). Never commit it, never put it in `frontend/`.
3. Create `backend/.env` from `backend/.env.example`:

```
FIREBASE_CREDENTIALS_PATH=C:/Users/you/secrets/clyra-service-account.json
CORS_ALLOWED_ORIGINS=http://localhost:5173
BOOTSTRAP_STAFF_EMAIL=
```
Use forward slashes (`/`) in the path, even on Windows.

### 4. Create the first Staff/Admin account (one time)
Public registration can never create staff, so bootstrap the first one securely:
1. Firebase Console → **Authentication → Users → Add user** → enter an email and a strong password.
2. Put that email in `backend/.env` as `BOOTSTRAP_STAFF_EMAIL=you@example.com`.
3. Start the backend (step 5). The log says `Bootstrap complete … is now STAFF`.
4. **Remove** `BOOTSTRAP_STAFF_EMAIL` from `backend/.env` afterwards. (It only works while no staff exists anyway.)
5. Sign in to Clyra as that user → **User Management** → create Doctor accounts (and more staff if needed).

### 5. Run the backend
```bash
cd backend
mvn spring-boot:run
```
Runs on <http://localhost:8080>. Run its tests with `mvn test`.

### 6. Run the frontend (second terminal)
```bash
cd frontend
npm install
npm run dev
```
Open <http://localhost:5173>.

## Environment variables

| File | Variable | Meaning |
|---|---|---|
| `frontend/.env` | `VITE_FIREBASE_*` | Public Firebase web config |
| `frontend/.env` | `VITE_API_BASE_URL` | Backend URL |
| `backend/.env` | `FIREBASE_CREDENTIALS_PATH` | Path to the service account JSON (secret file) |
| `backend/.env` | `CORS_ALLOWED_ORIGINS` | Allowed frontend origin(s) |
| `backend/.env` | `BOOTSTRAP_STAFF_EMAIL` | One-time first-staff promotion |

## Database (Firestore `users/{uid}`)

```json
{
  "uid": "firebase-auth-uid",
  "fullName": "Juan Dela Cruz",
  "email": "juan@example.com",
  "phoneNumber": "09123456789",
  "role": "PATIENT",
  "isActive": true,
  "createdAt": "<server timestamp>",
  "updatedAt": "<server timestamp>"
}
```
Roles: `PATIENT`, `DOCTOR`, `STAFF`. No passwords or private credentials are stored in Firestore
(passwords exist only inside Firebase Authentication, hashed by Google).

Validation: password 8–64 chars with upper, lower, digit and symbol; phone must be a PH mobile number
(`09XXXXXXXXX` or `+639XXXXXXXXX`). Change the regexes in `ValidationPatterns.java` and `frontend/src/utils/validators.js` together if you need other formats.

## Manual test checklist (use real Firebase accounts)

**Registration**
- [ ] Register a new patient → lands on Patient Dashboard.
- [ ] Firebase Console → Authentication shows the user; Firestore `users/{uid}` exists with `role: "PATIENT"`.
- [ ] Register again with the same email → "An account with this email already exists."
- [ ] Submit empty form → field errors. Mismatched passwords → "Passwords do not match."

**Login / logout**
- [ ] Valid login → correct dashboard. Wrong password → "Incorrect email or password."
- [ ] Refresh the page while signed in → still signed in.
- [ ] Log out → redirected to `/login`; visiting `/patient` redirects back to `/login`.

**Roles**
- [ ] Patient, Doctor and Staff accounts each reach their own dashboard (and different sidebar menus).
- [ ] While signed in as Patient, open `/staff` or `/doctor` → 403 page.
- [ ] API check (replace `<TOKEN>` with a patient's ID token, e.g. from the browser Network tab):
  `curl -i http://localhost:8080/api/admin/users -H "Authorization: Bearer <TOKEN>"` → `403`;
  without the header → `401`.

## Git: commit and push

From the `clyra/` folder:

```bash
git init                         # skip if the folder is already a git repository
git status                       # CHECK: no .env files or service-account .json files may be listed
git add .
git commit -m "Implement Project Increment 1 - User Accounts and Authentication"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git   # skip if already added
git push -u origin main
```

If you ever committed a service account key by mistake, **delete that key in Firebase Console → Service accounts and generate a new one** – removing the file from git is not enough.

---

# Increment 2 – User Profile and Password Management

| Feature | How it works |
|---|---|
| **View/edit profile** | `PATCH /api/users/me` (name + phone only). The target account is taken from the verified Firebase token, never from the request, so nobody can edit another user's profile. Email and role are read-only. Input is validated on the frontend and the backend. |
| **Forgot password** | "Forgot password?" on the login page → Firebase emails a secure reset link with a single-use code that expires after 1 hour. The new password is hashed by Firebase. The same message is shown whether or not the email exists. |
| **Change password** | The user enters the current password (Firebase re-authenticates), a new password that meets the strength rules and a confirmation. Firebase hashes and stores it, the old password stops working immediately, and the user is signed out to log in again. |

Routes: `/profile`, `/change-password` (any signed-in role), `/forgot-password` (public).

Optional: customise the reset email text in Firebase Console → Authentication → Templates → Password reset.

Git (branch for this increment):
```bash
git checkout -b increment-2-profile-password
git add .
git commit -m "Implement Project Increment 2 - User Profile and Password Management"
git push -u origin increment-2-profile-password
```

---

# Increment 3 – Appointment Scheduling (core system)

The core purpose of Clyra: patients book appointments with doctors, doctors publish when they are available, and everyone manages appointments from their own dashboard.

| Role | What they can do |
|---|---|
| **Doctor** | Set weekly availability (days, time ranges, 15/30/45/60-minute slots). See their patients' appointments. Confirm, complete or cancel them. |
| **Patient** | Pick a doctor and date, see only the doctor's real open slots, book with a reason. View, reschedule or cancel their own appointments. |
| **Staff** | See every appointment and confirm, complete or cancel any of them. Set or adjust any doctor's availability. |

**Workflow:** doctor sets availability → patient books (status `PENDING`) → doctor/staff confirms (`CONFIRMED`) → visit happens → doctor/staff marks `COMPLETED`. Cancelling frees the slot. Rescheduling returns an appointment to `PENDING`.

## Business rules (enforced in the backend)
* A slot must lie inside the doctor's availability for that weekday and be in the future (clinic time, default `Asia/Manila`, set `CLINIC_ZONE` to change). Bookings are allowed up to 60 days ahead.
* **No double booking:** the appointment and a lock document `appointmentSlots/{doctor_date_time}` are created in one Firestore transaction. If two patients race for the same slot, the second gets HTTP 409.
* A patient cannot hold two active appointments at the same date and time.
* Patients only touch their own appointments; doctors only their own; staff all. Checked by role on the URL **and** by ownership in the service.
* Allowed status changes: `PENDING → CONFIRMED`, `CONFIRMED → COMPLETED` (on/after the appointment date), and cancel from `PENDING`/`CONFIRMED`. Patients cannot cancel or move past appointments.
* Availability is validated: end after start, no overlapping ranges, each range at least one slot long, max 6 ranges per day.

## New API
| Method & path | Who |
|---|---|
| `GET /api/doctors` | any signed-in user |
| `GET /api/doctors/{uid}/slots?date=YYYY-MM-DD` | any signed-in user |
| `POST /api/appointments` | PATIENT |
| `GET /api/appointments/my` | PATIENT |
| `PATCH /api/appointments/{id}/reschedule` | PATIENT (own) |
| `PATCH /api/appointments/{id}/cancel` | patient (own), doctor (own), staff |
| `PATCH /api/appointments/{id}/status` | DOCTOR (own), STAFF |
| `GET /api/doctor/appointments` | DOCTOR |
| `GET` / `PUT /api/doctor/availability` | DOCTOR |
| `GET /api/admin/appointments` | STAFF |
| `GET` / `PUT /api/admin/availability/{doctorUid}` | STAFF |

## New Firestore collections
`availability/{doctorUid}` (weekly ranges + slot length), `appointments/{id}` (patient, doctor, date, time, reason, status) and `appointmentSlots/{doctor_date_time}` (the booking lock). The existing `firestore.rules` already block all browser access to them; only the backend (Admin SDK) reads and writes.

## Try it end to end
1. Sign in as **Staff** → *User Management* → create a **Doctor** account.
2. Sign in as that **Doctor** → *My Schedule* → add today's/tomorrow's weekday ranges → *Save availability*.
3. Register/sign in as a **Patient** → *Book Appointment* → pick the doctor and date → choose a slot → add a reason → *Book*.
4. As the **Doctor** → *Patient Appointments* → *Confirm*. Try booking the same slot as a second patient (it shows as taken).
5. As the **Patient** → *My Appointments* → *Reschedule* or *Cancel*, then check the freed slot reappears.
6. As **Staff** → *Appointments* to see everything.

Git (new branch for this increment):
```bash
git checkout -b increment-3-appointments
git add .
git commit -m "Implement Project Increment 3 - Appointment Scheduling"
git push -u origin increment-3-appointments
```

## Running the backend tests

The tests use JUnit 5, Spring Boot Test and MockMvc. They need **no** Firebase account: Firebase and
Firestore are replaced by mocks, so nothing external is called.

```bash
cd backend
mvn test
```

All tests must pass (`BUILD SUCCESS`). The suite covers valid requests, invalid input (400), missing or
invalid tokens (401), role and ownership checks (403/404), booking conflicts (409), and failures or
timeouts of the external database (503).