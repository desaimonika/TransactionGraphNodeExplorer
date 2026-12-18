# Transaction Graph Node Explorer

A Spring Boot REST service that explores a static, hierarchical transaction
graph: every **node** represents a logical entity (an account / bucket of
activity) and owns zero or more **transactions**. Hierarchy is defined purely
by each node's `parentId`.

## Tech stack

- Java 17
- Spring Boot 3.5.6 (`spring-boot-starter-web`)
- Maven (wrapper included, no local Maven install required)
- JUnit 5, Mockito, AssertJ, Spring Boot Test (`TestRestTemplate`)
- springdoc-openapi (Swagger UI) for interactive API docs

No database is used — the dataset is loaded once at startup into in-memory
maps (see [DESIGN.md](DESIGN.md)).

## Live demo

Deployed on Render (free tier — first request after idle may take ~20-30s to
wake up): https://transactiongraphnodeexplorer.onrender.com/swagger-ui/index.html

## Running

```bash
./mvnw spring-boot:run
```

The app starts on `http://localhost:8080`. The dataset is loaded from
`src/main/resources/transactions-graph-nodes.json` (20 nodes, 100
transactions) on startup — no extra setup needed.

## API docs (Swagger / OpenAPI)

With the app running:

- Swagger UI: http://localhost:8080/swagger-ui/index.html
- Raw OpenAPI 3 spec (JSON): http://localhost:8080/v3/api-docs

Swagger UI lets you browse all three endpoints, see their parameters/response
schemas, and fire requests straight from the browser — no Postman/curl needed.

## Deployment (Render)

A `Dockerfile` is included (multi-stage Maven build → JRE runtime image). To
deploy on [Render](https://render.com):

1. Push this repo to GitHub.
2. Render dashboard → **New** → **Web Service** → connect the repo.
3. Environment: **Docker** (Render auto-detects the `Dockerfile`, no build/
   start command needed).
4. Leave `PORT` unset — Render injects it automatically and the entrypoint
   (`--server.port=${PORT:8080}`) binds to it.
5. Deploy. Once live, the Swagger UI is public at:
   `https://<your-service-name>.onrender.com/swagger-ui/index.html`
   (raw spec at `/v3/api-docs`). Live instance:
   https://transactiongraphnodeexplorer.onrender.com/swagger-ui/index.html

Free-tier services spin down after ~15 min idle — the first request after a
quiet period can take 20-30s to wake back up.

## Running the tests

```bash
./mvnw test
```

22 tests: unit tests for the hierarchy/aggregation logic (`GraphServiceTest`,
mocked repository, covers orphans/cycles/validation) and end-to-end HTTP
tests against the real dataset (`GraphControllerIntegrationTest`).

## Dataset shape

```json
{
  "nodes": [
    {
      "id": "N1",
      "parentId": null,
      "name": "Node 1",
      "accountNumber": "ACC1001",
      "transactions": [
        { "txnId": "T1", "direction": "CREDIT", "txnType": "TRANSFER", "amount": 1050.0,
          "currency": "INR", "timestamp": "2025-01-01T10:00:00Z", "description": "..." }
      ]
    }
  ]
}
```

The shipped dataset intentionally includes one orphan: `N19` has
`"parentId": "N99"`, and `N99` does not exist in the dataset — this exercises
the "missing parent" edge case described below.

## Endpoints

### `GET /api/graph/nodes/{id}?maxDepth=1`

Returns the node's details, its level in the hierarchy, its ancestor chain,
its direct children (with their transactions), its own transactions, and the
flattened transactions of its direct children.

```bash
curl http://localhost:8080/api/graph/nodes/N1
```

```json
{
  "id": "N1",
  "parentId": null,
  "name": "Node 1",
  "accountNumber": "ACC1001",
  "level": 0,
  "isRoot": true,
  "isLeaf": false,
  "parentChain": [],
  "children": [ { "id": "N2", "parentId": "N1", "...": "...", "transactions": [ "..." ] }, "..." ],
  "transactions": [ "..." ],
  "nextLevelTransactions": [ "..." ],
  "childrenTree": []
}
```

- `level`: 0 for a root node (`parentId == null`) or a node whose `parentId`
  points at a node that doesn't exist (orphan); otherwise `parent.level + 1`.
- `isRoot`: `true` exactly when `level == 0`.
- `isLeaf`: `true` when the node has no direct children.
- `parentChain`: ordered root → direct parent (empty for a root/orphan node).
- `children` / `transactions` / `nextLevelTransactions` are always returned
  regardless of `maxDepth` — these are the core, non-optional parts of the
  response.
- Unknown node id → `404` with `{"error":"NODE_NOT_FOUND","message":"..."}`.

**`maxDepth` (bonus, depth-limited children tree)**

`maxDepth` is an *additive* query parameter (default `1`, valid range
`0`-`5`) purely for the nested `childrenTree` field:

- `maxDepth <= 1`: `childrenTree` is `[]` (use the flat `children` list).
- `maxDepth > 1`: `childrenTree` contains up to `maxDepth` nested generations
  of descendants, each carrying its own transactions.
- Out of range (`< 0` or `> 5`) → `400` with
  `{"error":"INVALID_PARAMETER", "message":"..."}`.

```bash
curl "http://localhost:8080/api/graph/nodes/N1?maxDepth=3"
```

### `GET /api/graph/nodes/{id}/aggregates` (bonus)

Per-level aggregates (node count, transaction count, total amount) for the
**subtree rooted at `{id}`**. `level` here is *relative* to the requested
node (the node itself is level 0), not its absolute level in the whole graph.

```bash
curl http://localhost:8080/api/graph/nodes/N1/aggregates
```

```json
{
  "nodeId": "N1",
  "levels": [
    { "level": 0, "nodeCount": 1, "transactionCount": 5, "totalAmount": 5750.0 },
    { "level": 1, "nodeCount": 2, "transactionCount": 10, "totalAmount": 15250.0 }
  ]
}
```

`totalAmount` is the **sum of absolute transaction amounts**, regardless of
`direction` (DEBIT/CREDIT) — the dataset only has positive amounts, but
`Math.abs` is applied defensively.

### `GET /api/graph/nodes/{id}/children-transactions` (optional)

Direct children's transactions only, with optional filters:
`minAmount`, `maxAmount`, `txnType` (one of `POS`, `ATM`, `TRANSFER`,
`SALARY`).

```bash
curl "http://localhost:8080/api/graph/nodes/N1/children-transactions?txnType=POS&minAmount=1000"
```

```json
{
  "id": "N1",
  "level": 0,
  "transactions": [
    { "nodeId": "N2", "transaction": { "txnId": "T6", "txnType": "POS", "amount": 1300.0, "...": "..." } }
  ]
}
```

Invalid `txnType`, or `minAmount > maxAmount` → `400 INVALID_PARAMETER`.

## Error format

Every error is `{"error": "CODE", "message": "..."}`:

| Code                | HTTP status | When                                                    |
|---------------------|-------------|----------------------------------------------------------|
| `NODE_NOT_FOUND`     | 404         | `{id}` doesn't exist in the dataset                      |
| `INVALID_PARAMETER`  | 400         | bad `maxDepth`, bad `txnType`, `minAmount > maxAmount`    |
| `CYCLE_DETECTED`     | 400         | a parentId / children chain loops back on itself         |
| `INTERNAL_ERROR`     | 500         | anything unexpected                                       |

## Assumptions

- `maxDepth` bonus range is `0`-`5` (spec says "default = 1, max = 5"; a
  separate sentence mentions "> 10" for the general cycle-detection
  requirement — treated as a looser, non-binding remark, not a second limit).
- `totalAmount` in aggregates = absolute sum of all transaction amounts
  (direction-agnostic).
- Node/transaction order in responses follows the order they appear in the
  source JSON array (the spec explicitly says not to assume the input is
  ordered by id, so no sorting is imposed either).
- `CYCLE_DETECTED` is surfaced as `400 Bad Request` (a malformed request
  against the current dataset state), not `500`.
