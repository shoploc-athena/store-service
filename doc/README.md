# Documentation

The architecture documentation of ShopLoc is shared by all services. It lives in the infrastructure repository, in [shoploc-infra/doc](https://github.com/shoploc-athena/shoploc-infra/tree/develop/doc). This page lists its documents and the sections about `store-service`.

| Document | Content | Sections about `store-service` |
|---|---|---|
| [ARCHITECTURE.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/ARCHITECTURE.md) | Services and their responsibilities, gateway, cities | 2 (state of the service), 3 (gateway routes, one instance per city) |
| [CODE_ARCHITECTURE.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/CODE_ARCHITECTURE.md) | Organisation of the code of each component | 3 (organisation by features, dependencies between packages), 6 and 7 (choices and limits) |
| [DATA.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/DATA.md) | Databases, schemas, migrations | 5 (`store_<city>` database: tables, migrations, demo data) |
| [COMMUNICATION.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/COMMUNICATION.md) | API contracts, errors, internal API, resilience | 3 (public API), 4 (errors), 5 (internal stock reservation API), 6 (retry of concurrent stock updates) |
| [ADR.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/ADR.md) | Architecture decisions | ADR-06 (one instance per city), ADR-07 (JWT checked locally), ADR-09 (internal key), ADR-10 (features until GLOP-180), ADR-14 (optimistic locking) |
| [RUN.md](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/RUN.md) | Start, check and test the platform | 3 (health and API documentation on port 8080), 8 (run the tests) |

The reasons behind the choices made before 18 October 2026 are in the course architecture file, [Dossier_Architecture_Technique_R2.pdf](https://github.com/shoploc-athena/shoploc-infra/blob/develop/doc/Dossier_Architecture_Technique_R2.pdf) (in French).

The API of this service, with its request and response fields, is described in the [README](../README.md) of this repository and, when the service runs, at `/swagger-ui.html`.
