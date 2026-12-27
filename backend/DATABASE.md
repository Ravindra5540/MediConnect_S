# Database Design

## Overview

The application uses MySQL 8 with InnoDB and `utf8mb4` text encoding. The
initial schema is created by the single migration
`src/main/resources/db/migration/V1__create_initial_schema.sql`. Every table
has a `BIGINT` auto-increment primary key. Where present, `created_at` defaults
to the current timestamp and `updated_at` is maintained automatically.

## Tables and columns

### `users`

- `id`: primary key.
- `email`: required, unique account email.
- `password_hash`: required password hash; never a raw password.
- `role`: required `ADMIN`, `DOCTOR`, or `PATIENT`.
- `is_active`: required account activation flag, default `TRUE`.
- `created_at`, `updated_at`: creation and last-update timestamps.

Admin accounts are user rows and do not need a profile row.

### `patient_profiles`

- `id`: primary key.
- `user_id`: required unique FK to `users.id`; one profile at most per user.
- `full_name`, `phone`: required patient contact details.
- `gender`, `date_of_birth`, `address`: optional profile details.
- `created_at`, `updated_at`: profile timestamps.

### `doctor_profiles`

- `id`: primary key.
- `user_id`: required unique FK to `users.id`; one profile at most per user.
- `specialist_id`: required FK to `specialists.id`; one specialist per doctor.
- `full_name`, `phone`, `qualification`: required professional/contact details.
- `experience_years`: required, nonnegative years of experience.
- `consultation_fee`: optional, nonnegative decimal fee.
- `bio`, `profile_image_url`: optional profile content.
- `is_accepting_appointments`: required flag, default `TRUE`.
- `created_at`, `updated_at`: profile timestamps.

### `specialists`

- `id`: primary key.
- `name`: required, unique specialty name.
- `description`: optional description.
- `is_active`: required flag, default `TRUE`.
- `created_at`, `updated_at`: timestamps.

### `doctor_availability`

- `id`: primary key.
- `doctor_id`: required FK to `doctor_profiles.id`.
- `day_of_week`: required ISO weekday, Monday `1` through Sunday `7`.
- `start_time`, `end_time`: required interval boundaries; start must be earlier.
- `slot_duration_minutes`: required positive slot length, default `30`.
- `is_active`: required flag, default `TRUE`.
- `created_at`, `updated_at`: timestamps.

Multiple intervals are allowed for a doctor on a weekday. The unique
constraint on `(doctor_id, day_of_week, start_time, end_time)` prevents
duplicate intervals.

### `availability_exceptions`

- `id`: primary key.
- `doctor_id`: required FK to `doctor_profiles.id`.
- `exception_date`: required date; unique per doctor.
- `exception_type`: required `UNAVAILABLE` or `CUSTOM_HOURS`.
- `start_time`, `end_time`: null for `UNAVAILABLE`; both required and ordered
  for `CUSTOM_HOURS`.
- `reason`: optional explanation.
- `created_at`, `updated_at`: timestamps.

`UNAVAILABLE` closes the whole date. `CUSTOM_HOURS` replaces the regular
weekly schedule for that date.

### `appointments`

- `id`: primary key.
- `patient_id`: required FK to `patient_profiles.id`.
- `doctor_id`: required FK to `doctor_profiles.id`.
- `start_at`, `end_at`: required interval; start must be earlier.
- `status`: required status, default `PENDING`; allowed values are `PENDING`,
  `CONFIRMED`, `REJECTED`, `COMPLETED`, and `CANCELLED`.
- `reason_for_visit`: required booking reason.
- `patient_notes`, `rejection_reason`, `cancellation_reason`: optional notes.
- `created_at`, `updated_at`: timestamps.

### `doctor_instructions`

- `id`: primary key.
- `appointment_id`: required unique FK to `appointments.id`, allowing at most
  one current/editable instruction record per appointment.
- `instruction_text`: required temporary instruction text.
- `created_by_user_id`: required FK to `users.id`.
- `created_at`, `updated_at`: timestamps.

These are temporary doctor instructions pending physical consultation. They
are **not prescriptions**; the system does not store medicines, dosage,
frequency, prescription documents, or prescription history.

### `notifications`

- `id`: primary key.
- `user_id`: required FK to `users.id`.
- `notification_type`, `title`, `message`: required notification content.
- `related_appointment_id`: optional FK to `appointments.id`; set to null if
  its referenced appointment is deleted.
- `is_read`: required flag, default `FALSE`.
- `created_at`: creation timestamp.
- `read_at`: optional time the notification was read.

### `refresh_tokens`

- `id`: primary key.
- `user_id`: required FK to `users.id`.
- `token_hash`: required unique token hash. Raw refresh tokens must never be
  stored.
- `expires_at`: required expiration timestamp.
- `revoked_at`: optional revocation timestamp.
- `created_at`: creation timestamp.

### `appointment_status_history`

- `id`: primary key.
- `appointment_id`: required FK to `appointments.id`.
- `old_status`: nullable for the initial booking; otherwise an allowed
  appointment status.
- `new_status`: required allowed appointment status.
- `changed_by_user_id`: required FK to `users.id`.
- `reason`: optional transition reason.
- `created_at`: transition timestamp.

## Relationships

```mermaid
erDiagram
    USERS ||--o| PATIENT_PROFILES : has
    USERS ||--o| DOCTOR_PROFILES : has
    SPECIALISTS ||--o{ DOCTOR_PROFILES : classifies
    DOCTOR_PROFILES ||--o{ DOCTOR_AVAILABILITY : schedules
    DOCTOR_PROFILES ||--o{ AVAILABILITY_EXCEPTIONS : overrides
    PATIENT_PROFILES ||--o{ APPOINTMENTS : books
    DOCTOR_PROFILES ||--o{ APPOINTMENTS : attends
    APPOINTMENTS ||--o| DOCTOR_INSTRUCTIONS : has
    USERS ||--o{ DOCTOR_INSTRUCTIONS : creates
    USERS ||--o{ NOTIFICATIONS : receives
    APPOINTMENTS o|--o{ NOTIFICATIONS : relates_to
    USERS ||--o{ REFRESH_TOKENS : owns
    APPOINTMENTS ||--o{ APPOINTMENT_STATUS_HISTORY : records
    USERS ||--o{ APPOINTMENT_STATUS_HISTORY : changes
```

`USERS` may also contain administrators, who need no profile. Unique profile
`user_id` columns enforce the one-to-zero-or-one profile cardinalities. Unique
`doctor_instructions.appointment_id` enforces the one-to-zero-or-one
instruction cardinality.

## Indexes and constraints

- Unique keys enforce user email, specialist name, one profile per user, one
  schedule interval per doctor/day, one exception per doctor/date, one
  instruction per appointment, and refresh token hash uniqueness.
- Foreign keys use `ON DELETE RESTRICT` to retain referenced users, profiles,
  doctors, specialists, appointments, and audit history. The nullable
  notification-to-appointment reference uses `ON DELETE SET NULL` so the
  notification itself can remain.
- Check constraints validate weekday range, positive slot duration,
  start-before-end ranges, exception-specific time fields, and nonnegative
  doctor experience/fee.
- Appointment indexes support patient history `(patient_id, start_at)`, doctor
  schedules `(doctor_id, start_at, end_at)`, and status/date queries
  `(status, start_at)`. Other indexes support specialties, availability,
  notifications, token expiry, instructions, and status history.
- Accounts, doctors, and patients are deactivated rather than deleted. The
  restricted foreign keys protect historical records and audit trails.

## Appointment status and concurrency

Appointment statuses are `PENDING`, `CONFIRMED`, `REJECTED`, `COMPLETED`, and
`CANCELLED`. Only `PENDING` and `CONFIRMED` appointments reserve a time slot;
rejected and cancelled appointments do not. Status changes are made in a
transaction and recorded in `appointment_status_history`, including the
initial booking (`old_status` is null).

A unique key on doctor and start time is not sufficient to prevent overlapping
intervals. The appointment booking service uses a database transaction and
pessimistically locks the relevant doctor row before checking for overlapping
active reservations:

```sql
existing.start_at < requested.end_at
AND existing.end_at > requested.start_at
```

The overlap check considers only `PENDING` and `CONFIRMED` appointments. The
doctor-row lock serializes concurrent booking attempts for the same doctor,
ensuring that overlapping bookings cannot both succeed. The overlap check and
appointment insertion occur within the same transaction.

## Flyway migration strategy

Flyway is enabled at `classpath:db/migration` and validates applied migrations
before migration. The database `mediconnect` is created manually; Flyway
creates and evolves its tables when the application connects. Schema changes
must be made in a new, sequentially numbered, immutable migration rather than
editing a migration that has already been applied in a shared environment.
Hibernate schema generation remains `ddl-auto=none` until entity mappings are
implemented and reviewed.