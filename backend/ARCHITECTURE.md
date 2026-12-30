# Backend Architecture

## Style

MediConnect is organized as a modular monolith: one deployable Spring Boot
application, one database, and feature modules with explicit package
boundaries. Modules can use ordinary in-process Java calls; network services
and microservices are not part of this architecture.

## Package organization

All application code is rooted at `com.mediconnect`. Root-level packages are
reserved for `config`, `security`, and `common` concerns. Business capabilities
are organized by feature:

```text
com.mediconnect
├── config
├── common
│   ├── exception
│   ├── response
│   └── validation
├── security
├── auth
├── user
├── admin
├── patient
├── doctor
├── specialist
├── appointment
└── notification
```

As a feature is implemented, put its types in focused `controller`, `dto`,
`entity`, `repository`, and `service` subpackages as appropriate. Do not create
placeholder classes or empty packages merely to reserve this layout. Keep
feature-specific types inside their owning feature; put a type in `common`
only when it is genuinely shared.

## Layer responsibilities

- **Controller:** Defines the HTTP/REST boundary, binds and validates request
  input, invokes an application service, and maps results to HTTP responses.
- **DTO:** Defines request and response data contracts. DTOs are separate from
  persistence entities so API changes do not expose database mappings.
- **Service:** Implements use cases, business rules, transaction boundaries,
  and coordination between features.
- **Repository:** Provides persistence operations, normally through Spring Data
  JPA. It does not own HTTP behavior or business workflows.
- **Entity:** Represents persisted state and its database relationships. It is
  not used directly as an API contract.

## Request flow

An HTTP request enters a controller, where request data is bound and validated.
The controller calls a service; the service applies business rules and
coordinates repositories inside the appropriate transaction. Repositories use
JPA/Hibernate to access MySQL. The service returns a result that the controller
maps to a response DTO and HTTP status. Shared exception handling and response
types belong in `common` when introduced. Authentication uses stateless JWT
access tokens, BCrypt password hashes, and the existing hashed refresh-token
persistence.

The public authentication endpoints are `POST /api/auth/register/patient`,
`POST /api/auth/login`, `POST /api/auth/refresh`, and `POST /api/auth/logout`.
Configure `JWT_SECRET` with at least 32 UTF-8 bytes; access-token lifetime
defaults to 900 seconds and refresh-token lifetime to 2,592,000 seconds and
can be overridden with `JWT_ACCESS_TOKEN_TTL_SECONDS` and
`JWT_REFRESH_TOKEN_TTL_SECONDS`. Refresh credentials are high-entropy random
values persisted only as SHA-256 hashes. Refresh is single-use: it revokes the
presented token and issues a replacement. Reuse revokes all refresh sessions
for that account. Logout also revokes all account refresh sessions so it
serializes safely with rotation; already-issued access tokens remain valid
until their short expiry.

## Suggested implementation order

1. Shared configuration, exception handling, response conventions, and
   validation support.
2. User and profile foundations, followed by specialist management.
3. Doctor availability and date-specific availability exceptions.
4. Appointment booking, status transitions, and status history.
5. Notifications and their appointment/user relationships.
6. Authentication, authorization, and refresh-token handling.
7. Administrative workflows and cross-feature integration.

This order is a dependency guide, not a mandate to implement future features
now.

## Service authorization boundary

Service parameters that identify a target user or an acting user are internal
service inputs, not proof of identity. Controllers must obtain the
authenticated identity from Spring Security's `SecurityContext` and pass it
to the relevant service operation; they must never forward a client-supplied
user ID as the authenticated actor. URL groups under `/api/admin/**`,
`/api/doctor/**`, and `/api/patient/**` are restricted to their matching roles.
Patient profile and appointment service operations enforce authenticated
ownership, with administrator access where appropriate. Patient-facing
instruction and notification operations also enforce ownership in the service
layer. Discovery endpoints expose only active specialists and doctors that are
active and accepting appointments.

## Admin API

The Admin API is rooted at `/api/admin/**` and requires the `ADMIN` role.
`GET /dashboard` reports profile and appointment totals, including counts for
each appointment status. Admin doctor routes create, list, view, update, and
activate/deactivate doctor accounts; patient routes list, view, and update
patient account/profile details. Specialist routes provide CRUD, with deletion
rejected while doctors reference the specialist. Appointment routes provide
system-wide views with optional status and start-time range filters. Responses
use DTOs and do not include password hashes or refresh-token data. Admin doctor
creation stores a BCrypt password hash and creates the account and profile
within one transaction.

## Patient API

The Patient API is rooted at `/api/patient/**` and requires the `PATIENT` role.
It provides self-profile updates, password changes, a patient dashboard,
active specialist and bookable-doctor discovery, available-slot lookup,
appointment booking/history/detail/cancellation, appointment instructions,
and in-app notification access. Patient identity is taken from the authenticated
principal for all self-service operations; booking requests contain no
patient-supplied account identity or contact fields.

Appointment booking delegates to the existing `AppointmentService` transaction:
it locks the doctor row, validates the requested slot and rechecks overlaps
against `PENDING` and `CONFIRMED` appointments before inserting the booking.
Displayed availability is advisory and is validated again when a booking is
submitted. Password changes verify the current password, store a BCrypt hash,
and revoke the patient's refresh-token sessions.
