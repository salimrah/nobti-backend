# nobti-backend

The backend of Nobti, an app for queues and appointments. Clients join a queue or book a visit, and
businesses manage their line, calendar, services and payments. It serves the mobile app (`nobti-mobile`)
and the admin console (`nobti-admin`).

**Built with** Java 21, Spring Boot 3.5, Gradle, PostgreSQL 16 and Redis 7. RabbitMQ is optional.

## Start it

You need Docker and Java 21.0.13 or newer. With an older one, times in Morocco are an hour off.

```bash
docker compose -f docker/docker-compose.dev.yml up -d    # PostgreSQL and Redis
SPRING_PROFILES_ACTIVE=dev LOG_MESSAGE_BODIES=true ./gradlew bootRun
```

- The API runs at `http://localhost:8080/api/v1`.
- The API documentation is at `http://localhost:8080/swagger-ui.html`.
- The database is created and updated at the start by Flyway.
- `LOG_MESSAGE_BODIES=true` shows login codes in the log, because no real SMS or email is sent.

`scripts/dev/run.sh` does the same on a Mac and can also leave the start to your IDE. With `--broker` it adds
RabbitMQ. There are versions for Linux (`run-linux.sh`) and Windows (`run.ps1`).

### Settings

The `dev` profile has a default for everything it needs, so no `.env` file is required. To change something, put
only those variables into `.env`; it is never committed. `.env.example` explains all of them. Do not copy it
unchanged: its empty values replace the defaults.

| Profile | For |
|---|---|
| `dev` | Your computer |
| `staging` | A test server |
| `prod` | The real server; secrets must be set, and senders that only pretend to send are refused |

## Test it

```bash
./gradlew test            # unit and architecture tests
./gradlew dockerTest      # integration tests with a real database (needs Docker)
./gradlew spotbugsMain    # static analysis
./gradlew :queue-management:test --tests '*QueuePositionTest'    # one class
```

GitHub Actions runs all of this for every pull request. It also searches for secrets, and tests a release, a
rollback and a restore.

## Architecture

One application made of modules (a *modular monolith*). Every module has the same layers (*hexagonal
architecture*), and dependencies point inwards:

```
interfaces ──► application ──► domain ◄── infra
 REST API       use cases      rules      database, Redis, Stripe, SMS
```

| Layer | Holds | Must not know |
|---|---|---|
| `domain` | Entities, value objects, events, and ports (interfaces for what the rules need) | Spring, HTTP, the other layers |
| `application` | Use cases: load, ask the domain, save | HTTP, WebSockets, `infra` |
| `infra` | Implementations of the ports | |
| `interfaces` | REST controllers | `infra` |

JPA annotations on entities and Spring's paging types in ports are accepted on purpose. They save a second set of
classes.

A large module looks like this. Small ones need fewer folders, and no layer has more than one level below it.

```
modules/queue-management/src/main/java/ma/nobti/queue/
├── domain/       model · port · event
├── application/  service · dto
├── infra/        persistence · adapter · listener · metrics
└── interfaces/   rest
```

### Where does new code go?

| It is... | Put it in |
|---|---|
| a rule about one object | the entity: `appointment.cancelByClient(...)` |
| a rule about several objects, or a calculation | a small class in `domain/model`, such as `DaySchedule` or `Money` |
| a step that loads, saves or sends | a service in `application/service` |
| a call to a database, a company or a device | a port in `domain/port` and its implementation in `infra` |

- Entities have no public setters. They change through methods with a meaning, such as `provider.approve()`.
- A module uses another one only through its ports, events and application services, never its entities or `infra`.
- Modules tell each other what happened with events through `EventBus`. Work that must not get lost is stored as a
  task in the database and retried (`EventTaskHandler`).

`ArchitectureTest` and `ModuleBoundaryTest` check these rules, so a break fails `./gradlew test`.

## Modules

| Module | What it does |
|---|---|
| `server-app` | The application itself: start, security, configuration files, migrations, integration tests |
| `shared-kernel` | What all modules share: events, errors, common ports |
| `shared-config` | Technical configuration: Redis, RabbitMQ, error answers, tracing |
| `identity-access` | Login with code, password, Google or Apple; tokens, two-factor login, audit log |
| `user-profile` | Profiles, roles, notification settings, visit history |
| `provider-directory` | Businesses: profile, services, approval, search, ratings, favorites |
| `queue-management` | Queues: join, leave, advance, waiting list, live updates |
| `appointment-booking` | Opening hours, free times and appointments |
| `payment-processing` | Payments, refunds and payouts to businesses |
| `notification-delivery` | Push, email, SMS and in-app messages |
| `admin-operations` | What the admin console needs |
| `activity-log` | Records what happens, for statistics |
| `ai-assist` | Reads services and prices from a photo (a fake model for now) |
| `media-storage` | Photos and documents |
| `loyalty-program`, `referral-program`, `provider-promotion`, `package-giftcard` | Points and rewards, invitations, discounts, packages and gift cards |
| `employee-management`, `provider-subscription`, `account-statement` | Staff and locations, plans, statements |
| `provider-announcement`, `provider-badge`, `provider-network`, `provider-qa` | Announcements, badges, partner businesses, questions |
| `service-reminder` | Reminders for the next visit |

A new folder in `modules/` with a `build.gradle.kts` becomes a module by itself. Add it to
`modules/server-app/build.gradle.kts` so that it is part of the application.

## Database

Migrations are in `modules/server-app/src/main/resources/db/migration`, named `V<date>_<time>__<what>.sql`.

- Never change a migration that is merged; add a new one.
- A new migration must also suit the version before it, because a rollback does not undo it.
- In production they run separately, before the new version starts (`scripts/migrate.sh`).
- Some class names are stored outside the code: in the database (Quartz jobs, event tasks) and in Redis (cached
  answers). Think of the stored data before you rename or move such a class.

## Other folders

| Folder | Holds |
|---|---|
| `build-logic/` | Our Gradle plugin with the setup all modules share |
| `gradle/libs.versions.toml` | The versions of all libraries |
| `docker/` | Images and compose files; production uses `docker-compose.prod.yml` |
| `k8s/` | Kubernetes files, for learning |
| `scripts/` | Release, rollback, migration, backup, restore, checks and load tests |
| `scripts/dev/` | Start and stop on your computer |

## Work on it

Branch from `main`, open a pull request, and squash-merge it once all checks pass.
