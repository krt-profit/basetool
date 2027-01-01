### Changed

- Backend, frontend and ingest use a shared native Rust readiness check in production to reduce CPU bursts. Production Compose requires the separate CA-only truststore.
- Failed native checks report a fixed failure phase. Backend GC and safepoint timings help operators identify JVM pauses during readiness checks.
