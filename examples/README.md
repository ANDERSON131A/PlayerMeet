# Example fixtures

These examples are executable with the Java core ConfigLoader and SITL ScenarioRunner on dev/core. The plan branch preserves their original specification-only versions. Routes use opaque endpoint aliases; namespace/instance/location expansion belongs to validated deployment mapping. Scenario setup can override the default policies (including enabling the disabled adaptive route). scenario emit implicitly uses alpha/community and a public scope by default; the runner should define this explicitly. Rows refer to source event IDs in trace, not necessarily raw UI strings. All time values are ISO-8601 durations except named daily rollover.

Scenarios illustrate only a subset of the full matrix. Implement all T01–T36; do not treat four example scenarios as complete coverage.
