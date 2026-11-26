# Trail-network engine

Pure Kotlin port of the prototype's trail network (`docs/prototype/switchback.html`,
section "trail network"): spatial index, edge splitting, run commits, crossings,
junction marks, stubs and the route planner's Dijkstra. Keep its thresholds
(`CELL=30`, `MATCH=14`, `SNAP=20`, loop minimum 80 m, …) exactly as the prototype
has them; they were tuned on real tracks.

Milestone 1 holds the geometry primitives the rest of the port builds on.
