# ADR-004: Java 21 offline core
Status: Accepted (user confirmed Java)

Use Java 21, standard library only. Compile with javac or the JDK compiler module, package with jar or jdk.jartool; no dependency downloads or Gradle required for the baseline. Core never imports a platform SDK. Tests use a cooperative deterministic pump and injected ports; future adapters must perform real I/O outside source game threads. In-memory snapshots are the SITL persistence model, not a production database.
