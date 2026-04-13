CREATE DATABASE IF NOT EXISTS suzhou_health_map
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE suzhou_health_map;

CREATE TABLE IF NOT EXISTS health_org_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    org_code VARCHAR(128) NOT NULL,
    org_name VARCHAR(255) NOT NULL,
    checkup_count BIGINT NOT NULL DEFAULT 0,
    input_address VARCHAR(512) NULL COMMENT 'Reserved for future Excel address column',
    manual_address VARCHAR(512) NULL COMMENT 'Reserved for future manual correction',
    resolved_address VARCHAR(512) NULL,
    longitude DECIMAL(10,6) NULL,
    latitude DECIMAL(10,6) NULL,
    geocode_status VARCHAR(16) NOT NULL,
    geocode_message VARCHAR(1000) NULL,
    source_file_name VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_health_org_record_status (geocode_status),
    KEY idx_health_org_record_org_name (org_name),
    KEY idx_health_org_record_coordinates (longitude, latitude)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
