CREATE DATABASE IF NOT EXISTS voltgrid;
USE voltgrid;

CREATE TABLE IF NOT EXISTS drivers (
    driver_id VARCHAR(40) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    membership_tier VARCHAR(20) NOT NULL,
    wallet_balance DOUBLE NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS vehicles (
    vin VARCHAR(17) PRIMARY KEY,
    license_plate VARCHAR(20) NOT NULL,
    model VARCHAR(80),
    connector VARCHAR(20) NOT NULL,
    battery_capacity DOUBLE NOT NULL,
    soc DOUBLE NOT NULL,
    vehicle_type VARCHAR(80) NOT NULL,
    driver_id VARCHAR(40) NULL,
    FOREIGN KEY (driver_id) REFERENCES drivers(driver_id)
);

CREATE TABLE IF NOT EXISTS charging_bays (
    bay_id VARCHAR(20) PRIMARY KEY,
    bay_row INT NOT NULL,
    bay_col INT NOT NULL,
    connector VARCHAR(20) NOT NULL,
    max_power_kw DOUBLE NOT NULL,
    status VARCHAR(20) NOT NULL,
    current_vin VARCHAR(17) NULL,
    FOREIGN KEY (current_vin) REFERENCES vehicles(vin)
);

CREATE TABLE IF NOT EXISTS charging_sessions (
    session_id VARCHAR(30) PRIMARY KEY,
    vin VARCHAR(17) NOT NULL,
    bay_id VARCHAR(20) NOT NULL,
    start_time DATETIME NOT NULL,
    end_time DATETIME NULL,
    initial_soc DOUBLE NOT NULL,
    final_soc DOUBLE NOT NULL,
    energy_kwh DOUBLE NOT NULL,
    status VARCHAR(20) NOT NULL,
    driver_id VARCHAR(40) NULL,
    FOREIGN KEY (vin) REFERENCES vehicles(vin),
    FOREIGN KEY (bay_id) REFERENCES charging_bays(bay_id),
    FOREIGN KEY (driver_id) REFERENCES drivers(driver_id)
);

CREATE TABLE IF NOT EXISTS reservations (
    reservation_id VARCHAR(30) PRIMARY KEY,
    vin VARCHAR(17) NOT NULL,
    bay_id VARCHAR(20) NOT NULL,
    start_time DATETIME NOT NULL,
    end_time DATETIME NOT NULL,
    status VARCHAR(20) NOT NULL,
    driver_id VARCHAR(40) NULL,
    FOREIGN KEY (vin) REFERENCES vehicles(vin),
    FOREIGN KEY (bay_id) REFERENCES charging_bays(bay_id),
    FOREIGN KEY (driver_id) REFERENCES drivers(driver_id)
);

CREATE TABLE IF NOT EXISTS transactions (
    invoice_number VARCHAR(30) PRIMARY KEY,
    session_id VARCHAR(30) NOT NULL,
    energy_kwh DOUBLE NOT NULL,
    base_rate DOUBLE NOT NULL DEFAULT 0,
    subtotal DOUBLE NOT NULL DEFAULT 0,
    discount_amount DOUBLE NOT NULL DEFAULT 0,
    tax_amount DOUBLE NOT NULL DEFAULT 0,
    amount DOUBLE NOT NULL,
    payment_mode VARCHAR(20) NOT NULL,
    billed_at DATETIME NOT NULL,
    FOREIGN KEY (session_id) REFERENCES charging_sessions(session_id)
);

CREATE TABLE IF NOT EXISTS battery_telemetry (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vin VARCHAR(17) NOT NULL,
    bay_id VARCHAR(20) NOT NULL,
    soc DOUBLE NOT NULL,
    recorded_at DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS charging_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id VARCHAR(30) NOT NULL,
    message VARCHAR(255) NOT NULL,
    logged_at DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS waiting_queue (
    vin VARCHAR(17) PRIMARY KEY,
    queued_at DATETIME NOT NULL,
    FOREIGN KEY (vin) REFERENCES vehicles(vin)
);

CREATE TABLE IF NOT EXISTS station_activity (
    activity_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    message VARCHAR(500) NOT NULL,
    logged_at DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS system_state (
    state_key VARCHAR(80) PRIMARY KEY,
    state_value VARCHAR(255) NOT NULL
);

INSERT IGNORE INTO drivers (driver_id,name,phone,membership_tier,wallet_balance) VALUES
('DRV-01','Alice Smith','9876543210','GOLD',100),
('DRV-02','Bob Jones','9876543211','STANDARD',50),
('DRV-03','Officer Davis','9110000000','VIP',300);

INSERT IGNORE INTO vehicles
(vin, license_plate, model, connector, battery_capacity, soc, vehicle_type, driver_id)
VALUES
('1HGCR2F83HA000101', 'EV-PASS-01', 'Tesla Model 3', 'CCS2', 75, 20, 'Personal EV', 'DRV-01'),
('2C4RC1CG5ER000102', 'EV-TAXI-02', 'Nissan Leaf Fleet', 'TYPE_2', 40, 15, 'Fleet (MetroCabs)', 'DRV-02'),
('3VW2B7AJ4FM000103', 'EV-AMB-911', 'Police Patrol EV', 'CCS2', 90, 10, 'EMERGENCY (Metro Police)', 'DRV-03');

INSERT IGNORE INTO waiting_queue(vin, queued_at) VALUES
('1HGCR2F83HA000101', CURRENT_TIMESTAMP),
('2C4RC1CG5ER000102', CURRENT_TIMESTAMP),
('3VW2B7AJ4FM000103', CURRENT_TIMESTAMP);

INSERT IGNORE INTO charging_bays
(bay_id, bay_row, bay_col, connector, max_power_kw, status)
VALUES
('BAY-01', 0, 0, 'CCS2', 60, 'AVAILABLE'),
('BAY-02', 0, 1, 'TYPE_2', 22, 'AVAILABLE'),
('BAY-03', 0, 2, 'CCS2', 60, 'AVAILABLE'),
('BAY-04', 0, 3, 'TYPE_2', 22, 'AVAILABLE');


select * from vehicles;
