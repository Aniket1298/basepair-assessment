## Run locally

Install a JDK (21+), Maven, and Node.js (22.12+), with `java`, `mvn`, `node`, and `npm` on your PATH. Set `JAVA_HOME` to your JDK if Maven needs it. The first startup needs access to the npm and Maven registries.

From the repository root, run:

```sh
node scripts/start.mjs
```

Open [Application](http://127.0.0.1:8080/). The command installs the locked frontend dependencies, builds Vue, and starts Spring Boot with both the UI and API on the same port. Stop it with Ctrl+C. If port 8080 is already in use, stop the other service or set `PORT` before running the command.

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | Port for the UI and API |
| `TASK_CONCURRENCY` | `3` | Maximum simultaneous tasks across all runs |
| `HTTP_BLOCKED_HOSTS` | Empty | Additional blocked hostnames and their subdomains, separated by commas |

Local data persists in `backend/data/`. Restarting the application preserves pipeline definitions and run records.

## Try a pipeline

1. Select **Create pipeline** and name it.
2. Add two **Delay** tasks and make the second depend on the first. Add an independent task to see work overlap.
3. Save it and select **Run pipeline**. The latest run opens automatically. Its table shows task state, start and finish times, duration, and any failure or skip reason.

An **HTTP GET** task uses a public HTTP or HTTPS URL and succeeds on HTTP 200. Other response codes appear in the task details along with the reason for failure.

## Design choices and tradeoffs

- **Persistence.** H2 runs in the same process and needs no database setup. Execution snapshots keep a run and its task states together in one database update. Storing snapshots as JSON makes ad hoc queries over individual tasks harder.
- **Scheduling.** A single scheduler validates dependency order against persisted task state and enforces a global concurrency limit. A failed task skips dependent tasks and leaves independent tasks eligible. On restart, interrupted tasks fail and queued work can proceed. The scheduler is designed for one application instance.
- **Live updates.** The dashboard polls known active runs once per second and stops polling completed runs. This keeps deployment simple at the cost of periodic requests and a short display delay. The dashboard shows the latest run per pipeline. The API also exposes paginated run history.
- **HTTP destinations.** The HTTP client connects only to permitted public IPv4 destinations on standard web ports and leaves redirects disabled. This limits the scope of calls the runner can make.

## Tests

Run the backend tests from the repository root with `mvn -f backend/pom.xml test`. The startup command verifies that the Vue production build compiles. The `postman/` directory also contains collections for pipeline validation, execution, scheduling, concurrency, and restart recovery. Those collections use the local test ports configured in their `baseUrl` variables.
