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
types belong in `common` when introduced. Security filters will be added in a
later milestone.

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
now. Authentication/security implementation is intentionally deferred.

## Service authorization boundary

The current service layer does not authenticate callers or enforce owner/admin
authorization. Service parameters that identify a target user or an acting user
are internal service inputs, not proof of identity. Future controllers must
obtain the authenticated identity from Spring Security's `SecurityContext` and
pass it to the relevant service operation; they must never forward a
client-supplied user ID as the authenticated actor. Before exposing these
operations through controllers, add authorization checks for profile and
notification ownership, doctor-only appointment/instruction operations, and
admin-only user, specialist, and doctor-specialist management.
