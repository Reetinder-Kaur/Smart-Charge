# Project Optimization Report

## Summary

This report reviews the listed project contributions and the optimizations made to them. “Fully optimized” depends on expected numbers of bays, sessions, and reports; the assessment below distinguishes code-level improvements from work that requires load measurements.

Three focused code optimizations were made:

1. VIN and license-plate validation patterns are compiled once and reused.
2. Each charging progress step updates vehicle SoC and inserts its telemetry row in one database transaction using one connection.
3. The report controller reads the top bill from an already sorted list instead of calculating it with another sort.

Charging is also scheduled with Java 21 virtual threads, with limits on active and pending tasks. This controls task growth but does not reduce database traffic.

## Component-by-component review

| Component | Purpose and project value | Optimization assessment |
|---|---|---|
| [StationConfig.java](../src/main/java/com/evstation/config/StationConfig.java) | Holds shared charging, tariff, and grid settings. | Static constants have negligible runtime cost. `STATION_NAME` appears unused; retain it if required by the assignment. Make settings configurable only if deployments need to change them without recompiling. |
| [PaymentMode.java](../src/main/java/com/evstation/enums/PaymentMode.java) | Provides typed payment choices rather than arbitrary strings. | Already lightweight; no performance change is needed. The checkout flow currently uses `WALLET`; verify whether the other modes are intended to be supported yet. |
| [ChargingSession.java](../src/main/java/com/evstation/model/ChargingSession.java) | Holds a vehicle’s session, timing, charge, and energy data. | Its basic operations are inexpensive. Long-term history retention—not this data class—is the scalability concern. |
| [Bill.java](../src/main/java/com/evstation/model/Bill.java) | Stores the calculated invoice as an effectively immutable object. | Final fields make it simple and safe to share. No performance change is needed. |
| [InputValidator.java](../src/main/java/com/evstation/validation/InputValidator.java) | Validates VINs, plates, battery capacity, and SoC input. | **Improved:** VIN and plate regexes are compiled once and reused; case conversion uses `Locale.ROOT`. Previously, `String.matches` recompiled the regex for each call. |
| [ReceiptFormatter.java](../src/main/java/com/evstation/validation/ReceiptFormatter.java) | Formats the checkout receipt. | Its shared `DateTimeFormatter` and pre-sized `StringBuilder` are good choices. Replacing all `String.format` calls might save a little, but receipts are infrequent; readability is more valuable here. |
| [IBillingStrategy.java](../src/main/java/com/evstation/strategy/pricing/IBillingStrategy.java) | Lets billing use interchangeable pricing rules. | The interface adds negligible runtime cost and helps maintainability. No optimization is needed. |
| [DynamicTariffStrategy.java](../src/main/java/com/evstation/strategy/pricing/DynamicTariffStrategy.java) | Calculates the rate from the session’s start time and peak hours. | Constant-time calculation, performed once per bill. Already efficient. |
| [BillAmountComparator.java](../src/main/java/com/evstation/comparator/BillAmountComparator.java) | Sorts bills by amount for reporting. | The comparison itself is cheap. Sorting cost grows with the number of bills, as expected. |
| [EVStationException.java](../src/main/java/com/evstation/exception/EVStationException.java) | Provides a common exception type for domain errors. | Exceptions are used on error paths, not routine processing paths; optimizing their construction is unnecessary. |
| [SessionHistory.java](../src/main/java/com/evstation/repository/SessionHistory.java) | Tracks active and completed sessions and returns protected snapshots. | Synchronization and copied snapshots favor safety. Active lookup is linear, but active sessions are limited by bays. **Future concern:** completed sessions accumulate in memory without a limit. |
| [ChargingSimulationTask.java](../src/main/java/com/evstation/concurrency/ChargingSimulationTask.java) | Simulates one vehicle’s SoC increases and session completion. | It keeps the existing 5% progress and telemetry samples. Its database writes were optimized as described in the JDBC section. |
| [BillingService.java](../src/main/java/com/evstation/service/BillingService.java) | Computes energy cost, discount, tax, and invoice data. | The calculation is constant time. No meaningful performance improvement is needed. |
| [MenuController.java](../src/main/java/com/evstation/app/MenuController.java) | Wires the application and manages charging task execution. | Java virtual threads handle blocking tasks; semaphores cap active and pending work. Defaults are up to 8 active and 32 pending tasks. This avoids unbounded task growth. The former emergency thread-priority hint is not supported by virtual threads; emergency tasks do not currently jump ahead in the queue. |
| [EVStationApp.java](../src/main/java/com/evstation/app/EVStationApp.java) | Starts the application and menu. | Its minimal entry-point design is appropriate; no optimization is needed. |
| [StationReportController.java](../src/main/java/com/evstation/app/StationReportController.java) | Displays bills, totals, and vehicle reports. | **Improved:** after sorting bills, it reads the top bill from the first item instead of performing another sort/report calculation. |
| [StationAnalytics.java](../src/main/java/com/evstation/analytics/StationAnalytics.java) | Calculates low-battery vehicles, revenue, top bills, and energy statistics. | Suitable for current-sized lists. For very large histories, top-*k* bills could avoid sorting the entire collection. `distinct()` does not deduplicate by invoice number because `Bill` does not define value equality. `skipBills` has no application caller; keep it if required by the assignment. |
| [StationFileWriter.java](../src/main/java/com/evstation/filehandling/StationFileWriter.java) | Writes invoices, vehicle CSV, activity, and telemetry files. | Buffered writing is suitable for the current event rate. `readActivity` loads the full history, which could become costly; read recent entries or paginate if logs grow. `copyTextFile` is unused by the app, and `countTokens` is only used in a test; retain them if required by the rubric. |
| [RecordManager.java](../src/main/java/com/evstation/generics/RecordManager.java) | Demonstrates a reusable, type-safe record collection using generics. | Add and size operations are inexpensive. It has no application caller, so it currently serves as a demonstration rather than an application performance feature. `getRecords()` returns an unmodifiable live view, not a thread-safe snapshot. |
| [TelemetryDAO.java](../src/main/java/com/evstation/dao/TelemetryDAO.java) | Persists battery telemetry and charging-log events. | **Improved:** `recordProgress` updates vehicle SoC and inserts the telemetry row in one transaction on one connection. Previously, those two operations opened separate connections. This halves connection acquisitions per progress step and avoids partial saves. It still executes both SQL statements and preserves each sample. |
| [StationActivityDAO.java](../src/main/java/com/evstation/dao/StationActivityDAO.java) | Stores and retrieves activity events in MySQL. | Works for modest logs. `findAll` loads every event; paginate or limit results for long-running deployments. |

## How the contribution covers key project areas

### JDBC

The DAOs connect Java operations to MySQL. The charging task previously saved SoC and telemetry separately; [TelemetryDAO](../src/main/java/com/evstation/dao/TelemetryDAO.java) now saves both atomically using one connection per progress step. That reduces connection overhead while keeping all readings.

This is not yet a full high-load JDBC solution: each step still opens a connection. A shared connection pool would be the next system-level improvement, but it belongs in the shared database layer and should be coordinated with its owner.

### Multithreading

[ChargingSimulationTask](../src/main/java/com/evstation/concurrency/ChargingSimulationTask.java) describes the work; [MenuController](../src/main/java/com/evstation/app/MenuController.java) schedules it on Java 21 virtual threads. Active and pending limits provide backpressure. [PowerLoadManager](../src/main/java/com/evstation/concurrency/PowerLoadManager.java) separately enforces the station’s 150 kW power limit.

Virtual threads reduce the cost of sleeping and waiting tasks; they do not increase database capacity or give emergency tasks queue priority.

### Generics

[RecordManager&lt;T&gt;](../src/main/java/com/evstation/generics/RecordManager.java) demonstrates a type-safe reusable collection without casting. It is not currently used by the app, so it has no effect on application performance.

### File handling

[StationFileWriter](../src/main/java/com/evstation/filehandling/StationFileWriter.java) handles file output and reads. Buffered writers are appropriate for the current usage. The main future issue is unbounded activity history, not the cost of writing a single invoice.

### Testing

The tests cover validation, file output, analytics, session history, and virtual-thread admission. [InputValidatorTest](../src/test/java/com/evstation/validation/InputValidatorTest.java) now also covers lowercase and invalid VIN/plate cases. The full custom test runner passed **36 tests** after the changes.

The tests do not prove performance under load, and the new transactional JDBC operation was not exercised against a live MySQL instance. To establish measured efficiency, the next step would be a load test that records connection counts and throughput with multiple concurrent charging sessions.

## Recommended next steps

1. Measure database connection counts and throughput under concurrent charging.
2. If the measured database load warrants it, coordinate adding connection pooling in the shared database layer.
3. Paginate or limit transaction and activity history before these tables grow substantially.
4. Add a load test for task admission, queue saturation, and permit release.
5. Add an integration test for `TelemetryDAO.recordProgress` using a test MySQL database.
