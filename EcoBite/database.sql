CREATE DATABASE IF NOT EXISTS ecobite;
USE ecobite;

CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(20) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(10) NOT NULL DEFAULT 'USER',
    user_type VARCHAR(10) NULL,
    full_name VARCHAR(50) NOT NULL,
    organization VARCHAR(100) NOT NULL DEFAULT '',
    phone VARCHAR(10) NOT NULL DEFAULT '',
    email VARCHAR(254) NOT NULL DEFAULT '',
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    must_change_password TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_login DATETIME NULL,
    INDEX idx_users_role_active (role, is_active)
);

CREATE TABLE IF NOT EXISTS food (
    id INT AUTO_INCREMENT PRIMARY KEY,
    food_name VARCHAR(50) NOT NULL,
    quantity DECIMAL(12,2) NOT NULL,
    type VARCHAR(10) NOT NULL,
    prepared_time DATETIME NOT NULL,
    expiry_time DATETIME NOT NULL,
    status VARCHAR(20) NOT NULL,
    price_per_kg DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    donor_id INT NULL,
    INDEX idx_food_donor_status (donor_id, status),
    CONSTRAINT chk_food_quantity_nonnegative CHECK (quantity >= 0),
    CONSTRAINT chk_food_price_nonnegative CHECK (price_per_kg >= 0),
    CONSTRAINT fk_food_donor FOREIGN KEY (donor_id) REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS app_settings (
    setting_key VARCHAR(60) PRIMARY KEY,
    setting_value VARCHAR(100) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

INSERT IGNORE INTO app_settings (setting_key, setting_value)
VALUES ('admin_commission_percent', '10.00');

CREATE TABLE IF NOT EXISTS marketplace_deals (
    id INT AUTO_INCREMENT PRIMARY KEY,
    food_id INT NOT NULL,
    ngo_id INT NOT NULL,
    donor_id INT NOT NULL,
    quantity DECIMAL(12,2) NOT NULL,
    price_per_kg DECIMAL(10,2) NOT NULL,
    admin_commission_percent DECIMAL(5,2) NOT NULL DEFAULT 10.00,
    status VARCHAR(24) NOT NULL,
    payment_method VARCHAR(20) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_market_deals_ngo_status (ngo_id, status),
    INDEX idx_market_deals_donor_status (donor_id, status),
    INDEX idx_market_deals_food_status (food_id, status),
    CONSTRAINT chk_market_deal_quantity_positive CHECK (quantity > 0),
    CONSTRAINT chk_market_deal_price_nonnegative CHECK (price_per_kg >= 0),
    CONSTRAINT chk_market_deal_commission_range
        CHECK (admin_commission_percent BETWEEN 0 AND 50),
    CONSTRAINT fk_market_deals_food FOREIGN KEY (food_id) REFERENCES food(id) ON DELETE RESTRICT,
    CONSTRAINT fk_market_deals_ngo FOREIGN KEY (ngo_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_market_deals_donor FOREIGN KEY (donor_id) REFERENCES users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS marketplace_messages (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    deal_id INT NOT NULL,
    sender_id INT NOT NULL,
    price_per_kg DECIMAL(10,2) NOT NULL,
    message VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_market_messages_deal_created (deal_id, created_at),
    CONSTRAINT fk_market_messages_deal FOREIGN KEY (deal_id)
        REFERENCES marketplace_deals(id) ON DELETE RESTRICT,
    CONSTRAINT fk_market_messages_sender FOREIGN KEY (sender_id)
        REFERENCES users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS requests (
    id INT AUTO_INCREMENT PRIMARY KEY,
    food_id INT NOT NULL,
    user_id INT NULL,
    receiver_name VARCHAR(100) NOT NULL,
    organization VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    admin_note VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_requests_user_status (user_id, status),
    CONSTRAINT fk_requests_food FOREIGN KEY (food_id) REFERENCES food(id),
    CONSTRAINT fk_requests_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS activity_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NULL,
    action VARCHAR(40) NOT NULL,
    details VARCHAR(500) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_activity_created (created_at),
    INDEX idx_activity_user (user_id),
    CONSTRAINT fk_activity_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    message VARCHAR(255) NOT NULL,
    type VARCHAR(20) NULL,
    ref_id INT NULL,
    is_read TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notifications_user_read (user_id, is_read),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id)
);

INSERT IGNORE INTO users
    (username, password, role, user_type, full_name, organization, phone, email)
VALUES
    ('admin',
     'sha256:ec0b17e0000000000000000000000001:ce2fd8266606f0af6329d569d86579599f33769efc3ecd1999326aee813ae618',
     'ADMIN', NULL, 'EcoBite Administrator', '', '', ''),
    ('ngo1',
     'sha256:ec0b17e0000000000000000000000002:126bc9b7191b382b4670d544340fc727e7d26f47bcda03d3bf9d26025456ad50',
     'USER', 'NGO', 'Demo NGO User', 'Demo Community NGO', '9876543210', 'ngo1@example.com'),
    ('donor1',
     'sha256:ec0b17e0000000000000000000000003:91901f99a28d65df150b1b83853b867dc7b7ade682795a54f740c60b0db06551',
     'USER', 'DONOR', 'Demo Donor User', 'Demo Food Donor', '9876543211', 'donor1@example.com');

INSERT INTO food (food_name, quantity, type, prepared_time, expiry_time, status) VALUES
('Rice', 10, 'HUMAN', NOW(), DATE_ADD(NOW(), INTERVAL 4 HOUR), 'AVAILABLE'),
('Dal', 5, 'HUMAN', NOW(), DATE_ADD(NOW(), INTERVAL 2 HOUR), 'AVAILABLE'),
('Bread', 2, 'HUMAN', NOW(), DATE_ADD(NOW(), INTERVAL 1 MINUTE), 'AVAILABLE'),
('Vegetable Scraps', 8, 'ANIMAL', NOW(), DATE_ADD(NOW(), INTERVAL 24 HOUR), 'AVAILABLE');
