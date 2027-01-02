# store-service

> Catalogue microservice of **ShopLoc**, a multi-city local commerce platform with click & collect, loyalty and merchant tools.

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4-brightgreen)

## Table of contents

1. [About](#about)
2. [Documentation](#documentation)
3. [Responsibilities](#responsibilities)
4. [Tech stack](#tech-stack)
5. [Getting started](#getting-started)
6. [Configuration](#configuration)
7. [API](#api)
8. [Authentication](#authentication)
9. [Running the tests](#running-the-tests)
10. [Project structure](#project-structure)
11. [Branching and commits](#branching-and-commits)
12. [CI/CD](#cicd)
13. [Eco-design](#eco-design)
14. [Project status](#project-status)
15. [Team](#team)

## About

ShopLoc connects customers, local merchants, the city hall and the merchants' association. The platform is split into microservices, each living in its own repository. **store-service** owns everything about shops and what they sell.

Other services:

| Service | Purpose |
|---|---|
| `user-service` | Accounts, roles, authentication, loyalty (VFP status, points) |
| `store-service` | **This repository.** Shops, catalogue, stock, favourites |
| `order-service` | Cart, orders, payment, pick-up |
| `notification-analytics-service` | Notifications, statistics and reports |
| `shoploc-frontend` | Web application (React) and gateway |
| `shoploc-infra` | Docker Compose, diagrams, shared documentation |

## Documentation

The architecture documentation of ShopLoc is shared by all services, in [shoploc-infra/doc](https://github.com/shoploc-athena/shoploc-infra/tree/develop/doc): architecture, decisions (ADR), code architecture, data, communication between services, run guide. [doc/README.md](doc/README.md) links to each document and lists the sections about `store-service`.

## Responsibilities

- Manage shops and their catalogue (products and services).
- Manage stock levels.
- Manage customers' favourite shops (only the customer id is stored, never a link to another service's database).
- Expose a REST API consumed by the front end and by `order-service`.

## Tech stack

| Area | Choice |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot, Spring Web, Spring Data JPA |
| Database | PostgreSQL 16; Testcontainers for integration tests |
| Migrations | Flyway |
| Build | Maven (Maven Wrapper included) |
| Container | Docker (multi-stage build) |
| CI/CD | GitHub Actions |
| Quality | JUnit 5, Mockito, SonarCloud |

## Getting started

### Prerequisites

- Java 21 (JDK)
- Git
- Docker Desktop (to run PostgreSQL)

No Maven installation is needed: use the wrapper (`mvnw`).

### Line endings (Windows)

The `.gitattributes` file fixes the line endings:

- `mvnw` always uses LF.
- `mvnw.cmd` is kept exactly as the Maven wrapper generates it, with CRLF. Git stores it and checks it out as it is, without converting it (`-text`).
- The other `*.cmd` files always use CRLF.

Without these rules, Git on Windows (`core.autocrlf=true`) reported `mvnw.cmd` as modified right after the clone, although its content was the same.

The expected state is:

```text
$ git ls-files --eol mvnw mvnw.cmd
i/lf    w/lf    attr/text eol=lf      mvnw
i/crlf  w/crlf  attr/-text            mvnw.cmd
```

`i/crlf` is normal for `mvnw.cmd`: the file is stored with CRLF on purpose.

If `git status` still shows `mvnw` or `mvnw.cmd` as modified after you pull a branch that contains `.gitattributes`:

1. Look at the change before touching anything: `git diff mvnw mvnw.cmd`. If you really edited a wrapper, keep your change and stop here. If you already staged something, check it with `git diff --cached mvnw mvnw.cmd` or stash it first.
2. If the diff only shows line endings (lines identical, only `^M` differs), restore the files from Git:

```bash
git restore mvnw mvnw.cmd
git status
```

3. Only if `git ls-files --eol mvnw` shows `i/crlf` (the index itself holds CRLF for `mvnw`), renormalize `mvnw` and commit the result in a dedicated commit:

```bash
git add --renormalize mvnw
```

Do not renormalize `mvnw.cmd`, its CRLF is the expected state. Do not use `git add --renormalize .` either: it stages every tracked change, including work you did not want in the commit.

### Run locally

```bash
# 1. Clone the repository
git clone https://github.com/shoploc-athena/store-service.git
cd store-service

# 2. Start a PostgreSQL database
docker run --name store-db -e POSTGRES_DB=store_db -e POSTGRES_USER=shoploc \
  -e POSTGRES_PASSWORD=shoploc -p 5432:5432 -d postgres:16-alpine

# 3. Set CITY and JWT_SECRET to the same values used by user-service.
#    JWT_SECRET must contain at least 32 UTF-8 bytes.

# 4. Start the service
./mvnw spring-boot:run        # on Windows: mvnw.cmd spring-boot:run
```

The service listens on `http://localhost:8080`.

**Note on database migrations:** Database schema is managed by Flyway. On first startup, all migrations in `src/main/resources/db/migration` are applied automatically. If you need to reset your local database:

```bash
docker stop store-db && docker rm store-db
# Then restart the container as shown above
```

### Run with Docker Compose

The full stack (database, services, gateway) is started from the `shoploc-infra` repository.

## Article images

| Method | Route | Access | Description |
|---|---|---|---|
| POST | `/api/stores/{storeId}/articles/{articleId}/images` | Owner | Upload an image (`multipart/form-data`, field `file`) |
| DELETE | `/api/stores/{storeId}/articles/{articleId}/images/{imageId}` | Owner | Delete an image |
| GET | `/api/articles/{articleId}/images/{imageId}` | Public | Download an image (published articles only) |

Rules: JPEG or PNG only (checked on the content, not on the file name), 2 MB maximum, 3 images maximum per article.
Images are resized to 1200 px maximum and rewritten without metadata (EXIF and GPS position are removed).
Errors: `415 UNSUPPORTED_IMAGE_TYPE`, `413 IMAGE_TOO_LARGE`, `409 IMAGE_LIMIT_REACHED`, `404 IMAGE_NOT_FOUND`.
In Docker, mount a volume on `/data/images` (see `shoploc-infra`) or the images are lost when the container is recreated.

## Stock

| Method | Route | Access | Description |
|---|---|---|---|
| GET | `/api/stores/{storeId}/articles/{articleId}/stock` | Public | Available and reserved quantities, `outOfStock` flag, `version` |
| PUT | `/api/stores/{storeId}/articles/{articleId}/stock` | Owner | Set `availableQuantity` (≥ 0) with the current `version` |
| POST | `/api/stores/{storeId}/articles/{articleId}/stock/reservations` | `ORDER_SERVICE` role | Reserve `quantity` (> 0) for `orderId` |
| POST | `.../stock/reservations/{reservationId}/consume` | `ORDER_SERVICE` role | Pick-up: removes the reserved quantity |
| POST | `.../stock/reservations/{reservationId}/release` | `ORDER_SERVICE` role | Cancellation: gives the quantity back to available |

Rules: stock is never negative and `0` means out of stock. Reserving moves a quantity from available to reserved,
so it cannot be sold twice. Reserve, consume and release are idempotent: replaying the same call returns the same
reservation and changes nothing. Concurrent writes (order, merchant, ERP) are detected with the stock `version`.
Errors: `409 INSUFFICIENT_STOCK`, `409 STALE_STOCK_VERSION`, `409 INVALID_RESERVATION_STATE`,
`409 RESERVATION_MISMATCH`, `409 NOT_A_PRODUCT` (the article is a service), `404 RESERVATION_NOT_FOUND`,
`400 INVALID_QUANTITY`. Reservations are reserved to order-service: customers and merchants receive `403`.
Until order-service authentication is defined (separate ticket), no user token can call them.
order-service reserves the stock of a whole order through the internal API below.

## Internal API (between services)

Called by `order-service` only. These routes are **not** forwarded by the nginx gateway (it only exposes
`/api/...`), and they need the header `X-Internal-Api-Key` with the key shared by the services
(`INTERNAL_API_KEY`). A missing or wrong key gives `401`; a user token is not accepted here.
The OpenAPI contract (`/v3/api-docs`, tag *Internal - stock reservations*) is the reference for the
WireMock stubs of order-service.

| Method | Route | Description |
|---|---|---|
| POST | `/internal/stock-reservations` | Reserve every line of an order, all or nothing |
| POST | `/internal/stock-reservations/{orderId}/release` | Order cancelled: put the reserved quantities back on sale |

```json
POST /internal/stock-reservations
{ "orderId": "4f6c...", "lines": [ { "articleId": "8a1c...", "quantity": 2 } ] }

201 Created (200 OK when the same call is replayed)
{ "orderId": "4f6c...",
  "reservations": [ { "id": "d02e...", "articleId": "8a1c...", "quantity": 2, "status": "RESERVED" } ] }
```

| Status | Meaning |
|---|---|
| `201` | Reserved: one `RESERVED` line per article, the available stock goes down |
| `200` | Same `orderId` and same lines already reserved: same result, stock and lines unchanged |
| `400` | `VALIDATION_ERROR` (no `orderId`, no lines, quantity not strictly positive, more than 100 lines), `INVALID_BODY`, `DUPLICATE_ARTICLE` |
| `401` | Missing or wrong internal key |
| `404` | `ARTICLE_NOT_FOUND`, unknown articles listed in `articles` |
| `409` | Nothing reserved: `INSUFFICIENT_STOCK` (each article out of stock or with too little stock in `articles`, with `requested` and `available`), `NOT_A_PRODUCT`, `RESERVATION_MISMATCH` (the order already reserved other lines), `STALE_STOCK_VERSION` |

Release answers `200` with the reservations, now `RELEASED`. A second release changes nothing and
answers `200` again. `409 INVALID_RESERVATION_STATE` if the order was already picked up (`CONSUMED`),
`404 RESERVATION_NOT_FOUND` if the order has no reservation.

Rules: available stock = stock minus the `RESERVED` quantities, never negative. Two orders for the last
item at the same time: only one gets it. The stock `version` (optimistic locking) detects the second write;
the whole call is then tried again from a fresh read (5 attempts at most), so the other order gets
`409 INSUFFICIENT_STOCK`. Calls for the same order are handled one after the other (PostgreSQL lock on the
order id, held until the end of the transaction): a replay sent while the first call is still running
answers `200`, and a different call for the same order answers `409 RESERVATION_MISMATCH`.
Consuming the stock at pick-up (`CONSUMED`) is not part of this API yet.

## Demo data

The Spring profile `demo` loads fictitious stores for the city of the instance (`CITY`), through the
repeatable Flyway migrations of `src/main/resources/db/demo/<city>/`. It is enabled only by
`docker-compose.demo.yml` in `shoploc-infra`, never in production (it replaces the `dev` profile there).

| City | Content |
|---|---|
| `lille` | 3 active stores with coordinates and opening hours, 5 published products each. "Pain aux figues" is out of stock; "Miel de Flandre" has a single item left. |
| `paris` | 1 store, 2 published products |

- The ids are fixed (listed in `shoploc-infra/doc/RUN.md`). The `ownerId` of each store is the id of a demo
  merchant of `user-service`, so the demo merchant sees their store.
- Restarting, or replaying a changed file, never creates a duplicate (`ON CONFLICT DO NOTHING`).
  Existing rows are not updated: reset with `docker compose down -v`.
- A file only accepts its own city: loading the Lille data in another city stops the migration.

```bash
SPRING_PROFILES_ACTIVE=demo CITY=lille ./mvnw spring-boot:run
```

## Configuration

All settings can be overridden with environment variables.

| Variable | Default | Description |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/store_db` | JDBC URL of the database |
| `DB_USER` | `shoploc` | Database user |
| `DB_PASSWORD` | `shoploc` | Database password |
| `CITY` | Required | City accepted in the authentication token (for example `lille`) |
| `JWT_SECRET` | Required | Shared HS256 secret used by `user-service`, at least 32 UTF-8 bytes |
| `IMAGES_DIR` | `/data/images` | Folder where article images are stored (mount a volume on it in Docker) |
| `INTERNAL_API_KEY` | Empty | Key shared with `order-service` for `/internal/**`, at least 32 UTF-8 bytes. Empty: every internal call gets `401` |

Never commit real secrets. Use environment variables or a local `.env` file (ignored by Git).

## API

| Method | Path | Description |
|---|---|---|
| GET | `/api/products?storeId=&page=0&size=20` | Public, paginated catalogue of published articles from active stores |
| POST | `/api/stores/{storeId}/articles` | Create an article and, for products, its initial stock |
| PUT | `/api/stores/{storeId}/articles/{id}` | Update an article, including publication status |
| GET | `/api/stores/{storeId}/articles?page=0&size=20` | List the owner's published and unpublished articles |
| POST | `/api/stores` | Create the store of the authenticated merchant |
| GET | `/api/stores/mine` | Read the store of the authenticated merchant |
| GET | `/api/stores/{id}` | Public page of a store |
| PUT | `/api/stores/{id}` | Replace the profile of the merchant's store (owner only) |
| GET | `/api/stores/{id}/opening-hours` | Public opening hours of a store, sorted by day then opening time |
| PUT | `/api/stores/{id}/opening-hours` | Replace the whole week of opening hours (owner only) |

### Create a store

`POST /api/stores` (role `MERCHANT`). The store is `ACTIVE` at once, since the merchant account was
already validated by the association. A merchant account has a single store.

| Field | Rule |
|---|---|
| `name` | Required, 1 to 150 characters |
| `description` | Optional, up to 2000 characters |
| `address` | Required, 1 to 255 characters |
| `latitude`, `longitude` | Optional, both or none; latitude from -90 to 90, longitude from -180 to 180; rounded to 6 decimals. A store without coordinates is visible but left out of itineraries. |
| `pickupExpiryDelayMin` | Optional integer greater than 0, default `60` (minutes a ready order stays available) |

The owner is always the user of the token (`sub`) and the status is always `ACTIVE`: these values are
never read from the body. The response contains the store with its `id` and `version`, and the
`Location` header gives its URL.

| Status | Meaning |
|---|---|
| `201` | Store created |
| `400` | Invalid field (`VALIDATION_ERROR`, with the list of `errors`) or malformed JSON / wrong type (`INVALID_BODY`) |
| `401` / `403` | No valid token / the caller is not a merchant |
| `409` | The merchant already has a store (`STORE_ALREADY_EXISTS`); also guaranteed by a unique constraint on `owner_id` |

### Read and update a store

- `GET /api/stores/mine` (role `MERCHANT`): the merchant's store, with `ownerId`, `status` and `version`;
  `404` (`STORE_NOT_FOUND`) if the merchant has no store yet.
- `GET /api/stores/{id}` (public, no token needed): `id`, `name`, `description`, `address`, `latitude`,
  `longitude` and `pickupExpiryDelayMin`. The owner, the status and the version are never shown.
  A `DISABLED` store returns `404` to everyone except its owner.
- `PUT /api/stores/{id}` (owner only): replaces the whole profile. The body has the same fields and rules
  as the creation, except that `pickupExpiryDelayMin` is required, plus the `version` read before the
  change. A missing optional field is erased: `latitude` and `longitude` set to `null` remove the
  position, a `null` `description` removes it. `ownerId` and `status` cannot be changed by this route
  (they are ignored if sent).

The `version` is an optimistic lock: it increases on each accepted `PUT`, even when the profile sent is
the same as the stored one. If it is not the current version
(the store was changed in the meantime, for example by two simultaneous requests), the answer is `409`
with code `STALE_STORE_VERSION` and nothing is changed: read the store again before saving.

| Status (`PUT`) | Meaning |
|---|---|
| `200` | Store updated, with its new `version` |
| `400` | Invalid field (`VALIDATION_ERROR`) or malformed JSON / wrong type (`INVALID_BODY`) |
| `401` / `403` | No valid token / not a merchant, or not the owner of this store |
| `404` | Unknown store (`STORE_NOT_FOUND`) |
| `409` | Stale version (`STALE_STORE_VERSION`) |

### Opening hours

The usual opening hours of a store are a list of ranges, in the local time of the store:

```json
[
  {"dayOfWeek": 1, "openTime": "09:00", "closeTime": "12:00"},
  {"dayOfWeek": 1, "openTime": "14:00", "closeTime": "19:00"},
  {"dayOfWeek": 6, "openTime": "09:00", "closeTime": "12:30"}
]
```

- `GET /api/stores/{id}/opening-hours` (public, no token needed): the week, sorted by day then by
  opening time. An empty list means the store is closed all week. Like the public page, a `DISABLED`
  store returns `404` to everyone except its owner.
- `PUT /api/stores/{id}/opening-hours` (owner only): the list replaces the whole saved week, in one
  transaction. The answer is the new week, sorted. Two replacements sent at the same time are applied
  one after the other (the store row is locked), so the result is always one of the two weeks.

| Field or rule | Constraint |
|---|---|
| `dayOfWeek` | Required, `1` (Monday) to `7` (Sunday) |
| `openTime`, `closeTime` | Required, `HH:mm` (`00:00` to `23:59`); `closeTime` after `openTime`, so a range cannot cross midnight |
| Ranges of one day | At most 4, and they must not overlap; a range may start when the previous one ends (`09:00-12:00` then `12:00-14:00`) |
| Whole list | Empty list allowed (closed all week); at most 28 ranges |

If one rule is broken, nothing is saved and the answer is `400` with code `VALIDATION_ERROR` and one
entry per problem in `errors`. `field` gives the position in the list, for example
`{"field": "[1].openTime", "message": "overlaps range [0] of the same day"}`.

| Status (`PUT`) | Meaning |
|---|---|
| `200` | Week saved; the new week, sorted |
| `400` | A rule is broken (`VALIDATION_ERROR`) or malformed JSON, not a list, wrong type (`INVALID_BODY`) |
| `401` / `403` | No valid token / not a merchant, or not the owner of this store |
| `404` | Unknown store (`STORE_NOT_FOUND`) |

Exceptional hours (closed days, holidays) are not part of this API.

### Public catalogue

`GET /api/products` requires no authentication. It includes only published
articles from stores whose status is `ACTIVE`. The optional `storeId` is a UUID;
an unknown store returns an empty page. Omit the parameter to browse all stores.

Pages are zero-based (`page=0` by default), with `size=20` by default and a maximum
of 100. Invalid integers, negative pages, sizes outside 1–100, invalid store IDs,
and offsets exceeding the database pagination range return `400 Bad Request`.
An otherwise valid page beyond the last result returns `200 OK` with empty
`content` and the total matching article count. Ordering is always by article
name, then ID for stable pagination; clients cannot override it with `sort`.

The response contains `content` and pagination metadata (`number`, `size`,
`totalElements`, `totalPages`). Each article contains exactly:

```json
{
  "id": "article-uuid",
  "storeId": "store-uuid",
  "storeName": "Maison Levain",
  "name": "Bread",
  "description": "Fresh bread",
  "priceCents": 125,
  "type": "PRODUCT",
  "inStock": true,
  "images": [
    { "id": "image-uuid", "url": "/api/articles/article-uuid/images/image-uuid" }
  ]
}
```

`type` is `PRODUCT` or `SERVICE`. Products are in stock only when their available
quantity is positive; services are always in stock. Images are ordered by
creation time, then ID; articles without images return `images: []`.
Exact stock quantities, reservation counts, file names and other internal image
metadata are never exposed.

Pagination selects article IDs in the database before fetching article details,
stores, stocks and images in one joined query. This avoids collection-fetch
pagination in memory and incomplete image lists. A non-empty page needs at most
three SQL queries (IDs, optional count, joined details), independent of the number
of articles and images. HTTP integration tests check this through JSON
serialization; test fixtures are rolled back after every test.

This replaces the walking-skeleton response (a bare array from the legacy
`product` table). Clients must now read `content`, use UUID article IDs, and
display integer `priceCents` rather than the old decimal `price`.

### Store owner articles

Article endpoints require a bearer JWT issued for the configured city by `user-service` and a merchant
whose user ID matches the store owner. Create requests contain `name` (1–150 characters), optional
`description`, `priceCents` (non-negative integer), `type` (`PRODUCT` or `SERVICE`) and optional
`published` (default `false`). Products may include `initialStock` (non-negative integer, default `0`);
services must not include it. Names are unique within each store.

Updates contain `name`, `description`, `priceCents`, `published`, and the current `version` from the
previous response; the article type cannot be changed. Duplicate names and stale versions return `409`.
These errors use `application/problem+json` with codes `ARTICLE_NAME_ALREADY_USED` and
`STALE_ARTICLE_VERSION`; a missing article returns `404` with code `ARTICLE_NOT_FOUND`.
There is no delete endpoint: set `published` to `false` to unpublish. Product responses include
`availableQuantity` and `reservedQuantity`. Authentication failures return `401`; a merchant who is
not the owner receives `403`. Prices are stored as integer cents.

The article API is stateless and accepts bearer tokens only in the `Authorization` header. It does not
authenticate using cookies, HTTP sessions, or token query parameters, so browsers do not automatically
attach authentication credentials to cross-site requests. CSRF protection is disabled for these endpoints
on that basis. If cookie- or session-based authentication is added, CSRF protection must be reconsidered
before enabling it.

## Authentication

The service checks itself the JWT issued by the user-service (HS256, no call to the user-service).
A token is refused with `401` if it is missing, expired, modified, or issued for another city.

| Route | Access |
|---|---|
| `GET /api/products/**`, `GET /api/stores/{id}`, `GET /api/stores/{id}/opening-hours`, `/actuator/health` | Public |
| `POST /api/stores`, `GET /api/stores/mine` | `ROLE_MERCHANT` |
| Other routes under `/api/stores/**` | `ROLE_MERCHANT`, and the store must belong to the caller (`403` otherwise, `404` if it does not exist) |
| `/internal/**` | Header `X-Internal-Api-Key` with `INTERNAL_API_KEY` (no user token) |
| Any other route | Valid token |

A **restricted token** (claim `pwd_change_required: true`, issued by the user-service when the password must be
changed at first login) is refused with `403 PASSWORD_CHANGE_REQUIRED` on every route, public routes included.
The password is changed in the user-service only. A token without this claim, or with `false`, is not affected.

Errors are returned as `application/problem+json` with a `code` field (`UNAUTHORIZED`, `FORBIDDEN`,
`PASSWORD_CHANGE_REQUIRED`, `STORE_NOT_FOUND`).

In Swagger (`/swagger-ui.html`), use the **Authorize** button and paste the token.

To protect a store route, call `StoreOwnershipChecker.requireOwnedStore(storeId, jwt)` in the controller
(`jwt` is a method parameter annotated with `@AuthenticationPrincipal`).

Required environment variables (the service refuses to start without them):

| Variable | Description |
|---|---|
| `JWT_SECRET` | Secret shared by all services, at least 32 bytes. Never commit it. |
| `CITY` | City of this instance. Tokens issued for another city are refused. |


### Documentation

- **Swagger UI** (interactive, available when the service is running): `http://localhost:8080/swagger-ui/index.html`
- **OpenAPI description** (JSON): `http://localhost:8080/v3/api-docs`
- **Technical documentation** (architecture, conventions, guides): [GitHub Wiki](https://github.com/shoploc-athena/store-service/wiki)

## Running the tests

```bash
./mvnw verify
```

Integration and repository tests run against a PostgreSQL container managed by Testcontainers. Docker is required to run tests. The first run downloads the PostgreSQL container image and may take a minute or two.

### Contracts consumed by order-service (GLOP-194)

```bash
./mvnw -B -Dtest=OrderServiceContractTest test
```

This focused test needs no Docker. It uses the real catalogue, store and internal reservation controllers,
JSON serialization, validation and security, with mocked storage services. It checks the consumed OpenAPI
fields and exports `target/contracts/store-service.json` (OpenAPI and actual HTTP responses).
The normal `verify` command runs it in CI as well.

The export covers store lookup, catalogue pagination, reservation creation/replay, insufficient stock,
unknown articles, invalid quantities, release and release errors. A valid user JWT cannot replace the
internal key; the key cannot open merchant routes. Existing database tests still check the reservation
transactions and stock changes.

The order-service CI checks out store-service
`develop`, regenerates this export and compares it with its checked-in consumed contract. Do not edit
exported JSON by hand or refresh the consumer baseline merely to bypass an incompatible change.

## Project structure

```text
store-service
├── .github/                  # CI workflows, PR template
├── src/main/java/com/shoploc/store   # Application code
├── src/main/resources        # Configuration
├── src/test/java             # Tests
├── Dockerfile                # Container image
├── pom.xml                   # Maven build
└── README.md
```

## Branching and commits

- `main`: stable code, protected, changes only through pull requests.
- `develop`: integration branch.
- `feature/<JIRA-KEY>-short-description`: one branch per task.
- Commits follow [Conventional Commits](https://www.conventionalcommits.org/), for example `feat(catalog): add product list endpoint [GLOP-33]`.

See [CONTRIBUTING.md](CONTRIBUTING.md) for the full workflow and review rules.

## CI/CD

A GitHub Actions pipeline runs on every push and pull request: build, tests, static analysis. After a push to `develop` or `main`, it also builds a Docker image and publishes it to the GitHub Container Registry.

## Eco-design

This project follows the French [RGESN](https://ecoresponsable.numerique.gouv.fr/publications/referentiel-general-ecoconception/) guidelines: minimal data collection, lightweight container images, CI workflows triggered only when needed, and no resources kept running when unused.

## Project status

| Item | Status |
|---|---|
| Store profile: create, read, update, public page | Done |
| Articles (products and services) and their publication | Done |
| Stock: public read, update by the owner | Done |
| Article images: upload, delete, download | Done |
| Public catalogue (`GET /api/products`, built from the articles) | Done |
| Internal API: stock reservation and release for `order-service` | Done |
| Demo data (`demo` profile, Lille and Paris) | Done |
| Database migrations (Flyway `V1` to `V5`; `V5` drops the legacy `product` table) | Done |
| Dockerfile, CI pipeline, SonarCloud and CodeQL analysis | Done |
| Opening hours | Done |
| Favourites | Not started |
| Code organised in layers (GLOP-180) | Done |

## Team

Master MIAGE, Université de Lille.

- Marie
- Lan
- Brunine
- Angela