# Design Notes

## Layering

```
web/            GraphController (HTTP only, no business logic) + response DTOs (records)
service/        GraphService — all hierarchy/aggregation logic
repository/     GraphRepository — loads the JSON once, exposes nodeById / childrenByParentId
model/          GraphNode, NodeTransaction — plain data, mirrors the JSON shape
exception/      Typed exceptions + a single @RestControllerAdvice mapping them to HTTP
```

The controller is a thin pass-through; `GraphService` owns every rule in the
assignment (level, parentChain, children, cycle detection, aggregates,
filtering). `GraphRepository` is intentionally "dumb" — it does no hierarchy
validation, so a bad dataset can never prevent the app from starting.

```mermaid
flowchart TD
    Client([Client]) --> Controller[web.GraphController<br/>HTTP only, no business logic]
    Controller --> Service[service.GraphService<br/>hierarchy / aggregation / cycle logic]
    Service --> Repository[repository.GraphRepository<br/>nodeById / childrenByParentId]
    Repository --> Model[model.GraphNode, NodeTransaction]
    Service -.throws.-> Exception[exception.*<br/>+ @RestControllerAdvice]
    Exception -.maps to HTTP.-> Controller
```

## Loading the data

On startup, `GraphRepository.loadData()` (`@PostConstruct`) reads
`transactions-graph-nodes.json` from the classpath via Jackson into two
structures, both built directly from however the array in the source file was
ordered:

- `Map<String, GraphNode> nodeById`
- `Map<String, List<GraphNode>> childrenByParentId`

No validation happens at load time — no cycle check, no orphan check. This
matters: a future dataset with a cycle must not crash the *application*, only
fail the specific *requests* that touch that cycle. Validation is therefore
deferred to request time, in the service layer.

## Level & parentChain

`GraphService.computeHierarchy(nodeId)` walks up the `parentId` chain once:

```
current = node
visited = {node.id}
while current.parentId != null:
    parent = nodeById.get(current.parentId)
    if parent == null: break                      // orphan -> stop, current is root-like
    if parent.id in visited: throw CycleDetected   // same id seen twice on the way up
    chain.add(parent.id)
    visited.add(parent.id)
    current = parent
level = chain.size()
parentChain = reverse(chain)                        // root -> ... -> direct parent
```

This single definition naturally covers every case in the spec:

- **Root** (`parentId == null`): loop doesn't execute, `level = 0`.
- **Orphan** (`parentId` set, target missing): loop breaks on the first
  iteration, `level = 0`, `parentChain = []`, `isRoot = (level == 0) = true`.
  Crucially this is *recursive* — if some other node's parent is this orphan,
  that node's level is `orphan.level + 1 = 1`, not re-flagged as root.
- **Cycle**: the `visited` set is shared across the whole walk for one
  request, so a node reappearing on its own ancestor path is caught
  immediately instead of looping forever.

```mermaid
flowchart TD
    Start["current = requested node<br/>visited = {node.id}"] --> Check{current.parentId<br/>== null?}
    Check -- yes --> Root["level = chain.size()<br/>isRoot = true"]
    Check -- no --> Lookup{"parent =<br/>nodeById.get(parentId)"}
    Lookup -- "not found" --> Orphan["break: orphan<br/>level = 0, parentChain = []"]
    Lookup -- found --> Seen{parent.id in<br/>visited?}
    Seen -- yes --> Cycle["throw CycleDetectedException"]
    Seen -- no --> Advance["chain.add(parent.id)<br/>visited.add(parent.id)<br/>current = parent"]
    Advance --> Check
```

Example graph (`N19 -> N99` is the orphan shipped in the sample dataset):

```mermaid
graph TD
    N1["N1 (root)"] --> N2
    N2 --> N3
    N3 --> N4
    N19["N19"] -.parentId.-> N99["N99 (missing)"]
```

Successful results are memoized in a `ConcurrentHashMap<String, HierarchyInfo>`
keyed by node id — the dataset is static after startup, so a computed level
never changes. A cyclic node is *not* cached (it always re-throws), which is
fine at this dataset size and keeps the cache free of poisoned entries.

## Children tree (`maxDepth`, bonus 5.1)

`buildChildrenTree(nodeId, remainingDepth, pathVisited)` is a DFS that:

- Returns `[]` once `remainingDepth` hits 0 (bounds the recursion no matter
  what the data looks like).
- Tracks `pathVisited` as the set of ids on the **current root-to-node path**
  only (added before recursing, removed after) — not every node seen so far.
  That distinction matters: two different branches may legitimately reach
  structurally similar subtrees, and only a node reappearing on its *own*
  ancestor path is a real cycle.
- Throws `CycleDetectedException` the moment a child id is already on that
  path.

## Level aggregates (bonus 5.2)

`accumulateSubtree(node, relativeLevel, pathVisited, acc)` is a DFS over the
subtree rooted at the requested node, using the same path-visited-set cycle
guard as the children tree. `relativeLevel` starts at 0 at the requested node
and increases by one per generation — it is **not** the node's absolute level
in the whole graph, only its depth within this particular subtree (documented
in README). `totalAmount` sums `Math.abs(amount)` per level, i.e. direction
(DEBIT/CREDIT) is ignored.

## Cycle detection, end to end (5.3)

Two independent traversal directions, two independent guards, same
technique (a `Set<String>` of ids currently "in progress" on the active
path):

| Direction                         | Where                          | Guard set scope                 |
|-----------------------------------|---------------------------------|----------------------------------|
| Up the `parentId` chain            | `computeHierarchy`               | whole walk for one node's ancestors |
| Down through children/descendants | `buildChildrenTree`, `accumulateSubtree` | current DFS path only |

Both report via `CycleDetectedException` → `400 Bad Request`,
`{"error": "CYCLE_DETECTED", "message": "..."}` — a cycle means the dataset
is malformed *relative to the requested node*, which is closer to a bad
request than a server fault. The real dataset shipped with this project has
no cycles (only the orphan `N19 -> N99`); this path is covered by
`GraphServiceTest` using a hand-built two-node cycle.

## Filtered children transactions (5.4)

`getChildrenTransactions` only looks at **direct** children (consistent with
the rest of the API's "direct child" semantics), validates `txnType` against
the fixed `{POS, ATM, TRANSFER, SALARY}` set and `minAmount <= maxAmount`
up front, then filters with a simple predicate chain. Each returned item
carries the owning child node's id so the caller can tell transactions from
different children apart.

## What I'd change to scale this further

- **Larger datasets**: replace the two in-memory maps with a real store
  (e.g. an embedded graph structure or H2 + JPA) behind the same
  `GraphRepository` interface — the service layer wouldn't need to change at
  all, since it only depends on `findById` / `findDirectChildren`.
- **Reloadable data**: currently loaded once at startup; a `/admin/reload`
  endpoint or a file-watcher could call `loadData()` again and swap the maps
  atomically (they're already published via a single field write, so readers
  would never see a half-built map).
- **Pagination**: `children-transactions` and `childrenTree` could return a
  lot of data for a very large/deep graph — both would benefit from
  pagination or a hard result-size cap once the dataset stops being ~100
  transactions.
