# VoltGrid V2

VoltGrid is a Java console application for EV charging, reservations, billing, and
database-backed charging records. It keeps the existing 2D bay grid, priority queue,
charging sessions, reservations, and menu workflow.

## First evaluation and current state

This comparison records the first evaluation in this work session and the current
working tree. The first evaluation was not a clean database run.

| Area | First evaluation | Current state |
|---|---|---|
| Startup | MySQL Connector/J was unavailable. The app fell back to memory mode, printed repeated DAO errors, and a background monitor printed power status every few seconds. | Database fallback is quiet and the console-only monitor has been removed. Add Connector/J to `lib/` to enable MySQL persistence; without it, the app runs in memory mode. |
| Menu structure | `MenuController` was about 649 lines and handled setup, menu dispatch, and most workflows itself. | `MenuController` is about 130 lines and delegates vehicle, charging, reservation, report, and arrival-demo work to focused classes. |
| Source inventory | The initial Git commit contained 43 Java source files under `src/main/java`. | The working tree has 64 main-source Java files: 57 classes, 5 enums, and 2 interfaces, plus 2 nested record types. That is 21 additional main-source files compared with the initial commit. |
| Reliability | Basic tests covered the grid, time slots, and vehicle behavior. | Input checks reject non-finite battery percentages and non-positive/non-finite battery capacity. Transaction statements and connections use try-with-resources. |
| Verification | Database persistence could not run without the MySQL driver. | The Java sources compile, and the plain-Java checks cover core behavior. Live persistence needs Connector/J, valid credentials, and the schema imported. |
| Repository evidence | The repository started with one initial commit. | At this review snapshot, the local history still has only that initial commit and the working changes are uncommitted. Add meaningful student-authored commits and contribution evidence before submission. |

The code remains a small Java console application. No web framework, service layer,
or other high-end infrastructure was added. The monitor was removed because it only
produced unsolicited terminal output and was not needed for the supplied rubric.

## Run and test in VS Code

1. Install JDK 25 (LTS) and the VS Code Java extensions, then open the `VoltGrid-V2` folder.
2. Open `src/main/java/com/evstation/app/EVStationApp.java` and select **Run** above `main`.
3. To run the checks, select **VoltGrid Basic Tests** from Run and Debug.

The Maven build targets Java 25, as configured in `pom.xml`. Tests are plain Java
classes and do not require JUnit. The VS Code launch task compiles them with Maven.
For MySQL persistence, place the MySQL Connector/J JAR in `lib/`; VS Code includes
JARs under that directory on the classpath. Without the driver, the app uses memory mode.

Run **VoltGrid Basic Tests** from Run and Debug to check the application behavior.

## MySQL setup

1. Start MySQL.
2. In MySQL Workbench or MySQL shell, run `database/voltgrid.sql`.
3. The app defaults to user `root` and password `dbms`. If your MySQL credentials differ, set:
   - `VOLTGRID_DB_URL=jdbc:mysql://localhost:3306/voltgrid`
   - `VOLTGRID_DB_USER=root`
   - `VOLTGRID_DB_PASSWORD=your_password`
4. Run the Java main file from VS Code. The launch configuration builds the Maven project and uses its dependencies, including MySQL Connector/J from `pom.xml`.

Charging runs on Java virtual threads, with a bounded number of active tasks
and pending tasks. By default, up to 8 tasks run and 32 more can wait. Configure
larger deployments with positive integer environment variables
`VOLTGRID_CHARGING_THREADS` (active-task limit) and
`VOLTGRID_CHARGING_QUEUE_CAPACITY` (pending-task limit). Requests are rejected
when both limits are full, preventing unbounded task growth.

If MySQL is unavailable, the menu continues in memory mode. JDBC persistence
requires the MySQL service, imported schema, and configured credentials.
On startup, the app adds the driver, bay occupancy, bill-detail, queue, and activity
columns/tables needed by the current version to an existing VoltGrid schema.

## Main menu

The menu supports bay display, vehicle registration, prioritized waiting, bay
allocation, background charging, checkout, reservations, revenue analytics, and
CSV/activity reports. It also includes a producer-consumer arrival demo.

## Three-person project ownership

This split keeps complete feature workflows together and balances the assigned
Java sources closely. Counts include production and test Java files and exclude
the shared root files `database/voltgrid.sql` and `README.md`.

| Member | Feature | Java files | Main deliverable |
|---|---|---:|---|
| **Person 1 - Vehicles and reservations** | Registration, driver/vehicle records, and advance booking | 26 | Register vehicles and drivers, reserve compatible bays and time slots, and cancel or check in bookings. |
| **Person 2 - Station, charging, and all multithreading** | Bay grid, queue, allocation, concurrent charging, and telemetry | 24 | Queue vehicles, allocate compatible bays, run charging sessions, and persist session/telemetry changes. |
| **Person 3 - Billing, reports, and integration** | Checkout workflow, bills, reports/files, shared JDBC setup, and app integration | 21 | Own checkout and billing, integrate startup/menu/schema, and run the full test suite. |

### Person 1 - Vehicles and reservations (26 Java files)

- **Console workflows:** `VehicleOperationsController`, `ReservationOperationsController`.
- **Vehicle/customer types:** `Vehicle`, `PersonalEV`, `CommercialEV`, `EmergencyEV`, `Driver`; `VehicleRegistry`.
- **Vehicle and reservation persistence/rules:** `VehicleDAO`, `DriverDAO`, `ReservationDAO`, `Reservation`, `TimeSlot`, `ReservationRepository`, `ReservationService`, `ReservationTimeComparator`.
- **Validation and domain values:** `InputValidator`, `ConnectorType`, `MembershipTier`, `ReservationStatus`, `DuplicateVehicleException`, `InvalidBatteryLevelException`, `ReservationConflictException`.
- **JDBC:** Own `VehicleDAO`, `DriverDAO`, and `ReservationDAO`; maintain the `vehicles`, `drivers`, and `reservations` schema fields with Person 3.
- **File handling:** Own vehicle CSV requirements and verify vehicle export through the shared `StationFileWriter`; Person 3 maintains that writer.
- **Tests:** Maintain `VehicleTest`, `TimeSlotTest`, and `InputValidatorTest`; update tests for changes to vehicle/reservation behavior.

### Person 2 - Station, charging, and all multithreading (24 Java files)

- **Station workflows:** coordinates with Person 1 on bay/queue menu actions; owns `ChargingOperationsController` and `VehicleArrivalDemo`.
- **Grid, hardware, and charging state:** `StationGridManager`, `ChargingBay`, `ChargingSession`, `ChargerUnit`, `EnergyMeter`, `BayStatus`, `StationConfig`, `SessionHistory`.
- **Queue and allocation:** `BayAllocationService`, `QueueManagerService`, `VehiclePriorityComparator`, `IPriorityStrategy`, `UnifiedPriorityStrategy`, `VehicleArrivalQueue`.
- **Charging execution and persistence:** `ChargingSimulationTask`, `PowerLoadManager`, `ChargingBayDAO`, `WaitingQueueDAO`, `ChargingSessionDAO`, `TelemetryDAO`, `BayUnavailableException`.
- **JDBC:** Own `ChargingBayDAO`, `WaitingQueueDAO`, `ChargingSessionDAO`, and `TelemetryDAO`; maintain their schema fields with Person 3.
- **File handling:** Own charging telemetry/log requirements and verify charging output through the shared `StationFileWriter`; Person 3 maintains that writer.
- **Tests:** Maintain `StationGridManagerTest` and add or update tests for charging and queue changes.
- **Multithreading:** This is the only person who owns thread creation, background charging, synchronized power allocation, producer-consumer coordination, and related tests.

### Person 3 - Billing, reports, and integration (21 Java files)

- **Checkout and billing:** `Bill`, `BillingService`, `IBillingStrategy`, `DynamicTariffStrategy`, `TransactionDAO`, `PaymentMode`, `ReceiptFormatter`, `BillAmountComparator`.
- **Reports and files:** `StationReportController`, `StationAnalytics`, `StationActivityDAO`, `StationFileWriter`, `RecordManager<T>`.
- **Application/JDBC integration:** `EVStationApp`, `MenuController`, `StationInitializer`, `DatabaseManager`, `EVStationException`.
- **JDBC:** Own `TransactionDAO`, `StationActivityDAO`, shared `DatabaseManager` setup, and integration of `database/voltgrid.sql`.
- **File handling:** Own the shared `StationFileWriter`, invoice/activity/report output, and `StationFileWriterTest`; Persons 1 and 2 verify their feature-specific outputs.
- **Tests:** Maintain `ProjectTests`, `StationAnalyticsTest`, and `StationFileWriterTest`; run the complete suite before integration.
- **Shared root files:** `database/voltgrid.sql` and this README. Feature owners propose database changes; Member 3 integrates and reviews shared schema changes.

Person 1 owns `VehicleOperationsController` as a whole, including its bay/queue
menu actions, while Person 2 owns the underlying grid, queue, and charging
classes. Person 2 owns `ChargingOperationsController` and all multithreading.
Person 3 coordinates checkout/reporting integration with Person 2. Each
controller has one primary owner; coordinate changes at feature boundaries.

Each person should create and explain their own meaningful commits. Review
cross-feature changes with the affected owner before merging.
### Class-by-class guide

The current inventory below covers all 64 Java source files under
`src/main/java`. The seven test source files are listed separately in the testing
section.

#### `app` — startup, menu dispatch, and console workflows

| Class | Purpose |
|---|---|
| `EVStationApp` | Application entry point; starts the console app. |
| `MenuController` | Displays the menu and routes each selection to its feature controller. |
| `StationInitializer` | Checks database availability, persists initial bays, and seeds sample vehicles, queue entries, and a reservation. |
| `VehicleOperationsController` | Handles the lot grid, vehicle registration, waiting line, and bay allocation. |
| `ChargingOperationsController` | Starts background charging and coordinates session checkout with billing. |
| `ReservationOperationsController` | Creates, lists, cancels, and checks in reservations. |
| `StationReportController` | Displays revenue analytics and exports vehicle/activity reports. |
| `VehicleArrivalDemo` | Runs the producer-consumer vehicle arrival demonstration. |

#### `analytics` — stream-based reports

| Class | Purpose |
|---|---|
| `StationAnalytics` | Finds low-battery vehicles, highest-energy sessions, revenue totals, and top bills using collection/stream operations. |

#### `comparator` — ordering rules

| Class | Purpose |
|---|---|
| `BillAmountComparator` | Sorts bills by amount, highest first. |
| `ReservationTimeComparator` | Sorts reservations by their time slots. |
| `VehiclePriorityComparator` | Orders waiting vehicles by priority score, then arrival time. |

#### `concurrency` — background work and coordination

| Class | Purpose |
|---|---|
| `ChargingSimulationTask` | Simulates charging on a background thread and updates session, vehicle, and telemetry records. |
| `PowerLoadManager` | Synchronizes power allocation and waits when station capacity is unavailable. |
| `VehicleArrivalQueue` | Provides a bounded, synchronized queue for the producer-consumer demo. |

#### `config` — shared constants

| Class | Purpose |
|---|---|
| `StationConfig` | Holds station name, pricing, grid dimensions, and charging-step settings. |

#### `dao` — JDBC persistence

| Class | Purpose |
|---|---|
| `ChargingBayDAO` | Inserts/updates and deletes charging-bay records. |
| `ChargingSessionDAO` | Inserts, completes, and deletes charging-session records. |
| `DriverDAO` | Loads and saves driver/customer records. |
| `ReservationDAO` | Inserts, updates status, and deletes reservation records. |
| `StationActivityDAO` | Saves and reads station activity entries in MySQL. |
| `TelemetryDAO` | Writes battery telemetry and charging-log records. |
| `TransactionDAO` | Saves a transaction for a completed bill. |
| `VehicleDAO` | Inserts/updates, queries, and deletes vehicle records. |
| `WaitingQueueDAO` | Loads and persists waiting-line entries and initial queue setup. |

#### `database` — connection access

| Class | Purpose |
|---|---|
| `DatabaseManager` | Reads JDBC settings from environment variables and opens database connections. |

#### `enums` — fixed domain values

| Enum | Purpose |
|---|---|
| `BayStatus` | Bay states such as available, occupied, charging, and reserved. |
| `ConnectorType` | Supported charging connectors. |
| `MembershipTier` | Driver tiers and their discount/priority multipliers. |
| `PaymentMode` | Supported payment types. |
| `ReservationStatus` | Reservation lifecycle states. |

#### `exception` — domain errors

| Class | Purpose |
|---|---|
| `EVStationException` | Base checked exception for station-specific errors. |
| `BayUnavailableException` | Reports missing or incompatible available bays. |
| `DuplicateVehicleException` | Reports duplicate vehicle VINs. |
| `InvalidBatteryLevelException` | Reports invalid battery state-of-charge values. |
| `ReservationConflictException` | Reports overlapping reservation slots. |

#### `filehandling` — local reports and records

| Class | Purpose |
|---|---|
| `StationFileWriter` | Writes invoices and CSV/telemetry files and reads/appends the activity log. |

#### `generics` — generic collection example

| Class | Purpose |
|---|---|
| `RecordManager<T>` | Stores generic records and exposes a read-only record view. |

#### `hardware` — simple station components

| Class | Purpose |
|---|---|
| `ChargerUnit` | Represents a charger’s connector, serial number, power, and efficiency. |
| `EnergyMeter` | Accumulates measured energy consumption. |

#### `layout` — physical bay grid

| Class | Purpose |
|---|---|
| `StationGridManager` | Builds the 2D bay grid, finds compatible free bays, and reports occupancy. |

#### `model` — station data and vehicle hierarchy

| Class | Purpose |
|---|---|
| `Vehicle` | Abstract vehicle data and shared SoC, comparison, and VIN equality behavior. |
| `PersonalEV` | Personal-use vehicle subtype. |
| `CommercialEV` | Fleet/commercial vehicle subtype. |
| `EmergencyEV` | Emergency vehicle subtype with emergency priority. |
| `Driver` | Driver identity, membership, and account data. |
| `ChargingBay` | Bay state, charger, and currently docked vehicle. |
| `ChargingSession` | Charging-session state, timing, and energy totals. |
| `Bill` | Calculated invoice and payment values for a session. |
| `Reservation` | Vehicle/bay booking and its lifecycle state. |
| `TimeSlot` | Validated time interval and overlap comparison. |

#### `repository` — in-memory application state

| Class | Purpose |
|---|---|
| `VehicleRegistry` | Stores vehicles and drivers and prevents duplicate VIN registration. |
| `SessionHistory` | Tracks active and completed charging sessions. |
| `ReservationRepository` | Stores reservations and finds conflicts for a bay. |

#### `service` — application rules

| Class | Purpose |
|---|---|
| `BayAllocationService` | Allocates compatible bays and releases them. |
| `BillingService` | Calculates bill totals using a pricing strategy. |
| `QueueManagerService` | Manages the synchronized priority waiting line. |
| `ReservationService` | Enforces reservation compatibility, conflicts, cancellations, and check-in. |

#### `strategy/pricing` — tariff calculation

| Type | Purpose |
|---|---|
| `IBillingStrategy` | Pricing-strategy contract. |
| `DynamicTariffStrategy` | Applies the configured peak-hour tariff. |

#### `strategy/priority` — waiting-line scoring

| Type | Purpose |
|---|---|
| `IPriorityStrategy` | Priority-scoring contract. |
| `UnifiedPriorityStrategy` | Scores emergency status, battery depletion, wait time, and membership. |

#### `validation` — user input and receipts

| Class | Purpose |
|---|---|
| `InputValidator` | Validates VINs, plates, battery capacity/SoC, and parses console numbers. |
| `ReceiptFormatter` | Formats a bill as a console receipt. |

## Database

Tables: `vehicles`, `charging_bays`, `charging_sessions`, `reservations`,
`transactions`, `battery_telemetry`, and `charging_logs`.

Vehicles connect to sessions and reservations. Charging bays connect to sessions
and reservations. Sessions connect to transactions.

JDBC uses `DriverManager`, `Connection`, `Statement`, `PreparedStatement`,
`executeQuery`, `executeUpdate`, `ResultSet`, parameter binding, and try-with-resources.

## Syllabus mapping

- OOP/inheritance/polymorphism: `model` and existing subclasses.
- Collections/generics: `ArrayList`, `PriorityQueue`, `HashMap`, `HashSet`,
  `Comparator`, and `RecordManager<T>`.
- Lambda/Stream: `StationAnalytics`, `filter`, `map`, `sorted`, `distinct`,
  `limit`, `forEach`, and method references.
- Threads: `ChargingSimulationTask`, `Thread.start`, `sleep`, `join`, interrupt,
  producer-consumer coordination, and thread priorities.
- Synchronization: `PowerLoadManager`, synchronized repositories and queues,
  `wait`, and `notifyAll`.
- JDBC: `DatabaseManager`, DAOs, prepared statements, result sets, and
  try-with-resources.
- Files: `StationFileWriter` uses `FileInputStream`, `FileOutputStream`,
  `FileReader`, `FileWriter`, buffered streams, and `StringTokenizer`.

## Viva walkthrough: highest-priority packages

1. **`app`** — show how a user action flows from the menu into a service.
2. **`model`** — explain inheritance, encapsulation, and how vehicle/session/bill
   objects represent station data.
3. **`service` and `repository`** — explain business rules and the role of
   collections in queueing, reservations, and session history.
4. **`concurrency`** — demonstrate independent charging tasks, synchronization,
   power waiting/release, and producer-consumer coordination.
5. **`database` and `dao`** — trace a prepared statement from a menu workflow to
   MySQL and describe result processing and resource handling.
6. **`filehandling`** — show invoice/CSV output and the stream classes used.
7. **`analytics` and `generics`** — explain a Stream pipeline and the generic
   `RecordManager<T>`.

For a short demonstration, register or select a vehicle, enqueue and allocate it,
start charging, inspect the grid, settle the session, then show its invoice and
the revenue/report output. Be ready to explain what still works in memory mode
when MySQL is not configured.

## Viva questions

- **Thread vs Runnable:** A thread executes code; `Runnable` defines the task and
  keeps it independent of threading.
- **Race condition:** Two threads can change shared state together, so bay and power
  operations are synchronized.
- **wait/notify:** The power manager waits when capacity is unavailable and notifies
  waiting tasks after power is released.
- **Background charging:** Each charging task runs independently so the menu can
  continue while charging proceeds.
- **PreparedStatement:** It binds parameters safely and reuses SQL execution.
- **Stream laziness:** Filtering and mapping build a pipeline that executes when a
  terminal operation such as `forEach`, `sum`, or `collect` runs.

## Architecture and data flow

The VS Code entry point is `EVStationApp.main()`, which creates `MenuController`.
The menu uses repositories for current in-memory state and DAOs for MySQL reads and
writes. Startup restores registered vehicles and drivers, bay occupancy,
reservations, and waiting queue entries. Charging threads use
`ChargingSimulationTask` and `PowerLoadManager` to update sessions, vehicle SoC,
bay occupancy, telemetry, and charging logs. Checkout saves the itemized bill and
wallet debit in one transaction, then records the invoice and station activity.

Generated invoices, CSV files, telemetry, and logs are written to the application's
current working directory. The application does not create folders, so run it from
a directory where it has permission to write files.
The database script is in `database/voltgrid.sql`.

## Testing evidence

Run the `VoltGrid Basic Tests` launch configuration in VS Code. Alternatively,
open `src/test/java/com/evstation/ProjectTests.java` and run its `main` method.

The tests verify the 2D bay grid, bay availability, reservation overlap, invalid
time-slot input, finite battery values and capacity, and vehicle VIN equality.
They use plain Java checks and report failures by throwing `AssertionError`.

| Test class | Checks |
|---|---|
| `ProjectTests` | Runs the plain-Java test classes. |
| `StationGridManagerTest` | Confirms eight bays are created and the first starts available. |
| `TimeSlotTest` | Checks overlap detection and rejects invalid time ranges. |
| `VehicleTest` | Checks SoC clamping and VIN-based vehicle equality. |
| `InputValidatorTest` | Rejects invalid capacity and non-finite/out-of-range SoC values. |
| `StationAnalyticsTest` | Checks Stream API filtering, sorting, revenue, and energy reports. |
| `StationFileWriterTest` | Checks CSV/activity file output and comma-separated token counting. |

Together, the current suite reports 22 passing checks.

## Limitations

- MySQL credentials must be configured locally; the application continues in
  memory mode when JDBC is unavailable.
- Charging remains a short console simulation; it does not control physical chargers.
- The SQLite/backup tools are not included; MySQL schema must be imported manually.
- GitHub history and individual commit evidence must be created from the team's
  own GitHub repository before submission.



Member 3 — Charging Simulation, Billing, Reports & Menu
21 classes
No.	Class name	Purpose
1	StationConfig.java	Station configuration 
2	PaymentMode.java	Payment modes enum
3	ChargingSession.java	Represents an active charging session
4	Bill.java	Stores billing information
 5	InputValidator.java	Validates user input
6	ReceiptFormatter.java	Formats payment receipts
7	IBillingStrategy.java	Billing strategy interface
8	DynamicTariffStrategy.java	Implements dynamic pricing 

9	BillAmountComparator.java	Compares bills by amount
10	EVStationException.java	Base custom exception
11	SessionHistory.java	Maintains charging-session history
12	ChargingSimulationTask.java	Runs charging simulation using threads
13	BillingService.java	Calculates and manages bills
14	MenuController.java	Controls the main menu
15	EVStationApp.java	Main application entry point
16	StationReportController.java	Handles station reports
17	StationAnalytics.java	Analyzes station records
18	StationFileWriter.java	Writes station data to files
19	RecordManager<T>.java	Generic record-management class
20	TelemetryDAO.java	Telemetry database operations
21	StationActivityDAO.java	Station activity database operations
Additional responsibilities
- File handling: invoices, vehicle exports, station activity, and per-session logs
- Tests: InputValidatorTest, StationFileWriterTest, StationAnalyticsTest
- Multithreading: ChargingSimulationTask using Runnable, sleep() and interruption handling
- Collections, generics, file handling and report generation.
Overall distribution
Member	Classes	Main focus
Member 1	21	Vehicles, queue and JDBC
Member 2	22	Reservations, hardware and power management
Member 3	21	Billing, simulation and reporting
Total	64	Complete project
Important: The file methods and test classes listed under additional responsibilities are extra tasks, not included in the 64 main-class count. Each class has one owner, and VehicleArrivalDemo is counted only once.