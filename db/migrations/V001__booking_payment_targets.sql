CREATE TABLE IF NOT EXISTS nirvana_payment.paymentTargets (
    bookingUuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    userUuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    amount INT NOT NULL,
    expiresAt DATETIME(6) NOT NULL,
    orderName VARCHAR(150) NOT NULL,
    status ENUM('OPEN', 'CLOSED') NOT NULL,
    PRIMARY KEY (bookingUuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
SELECT uuid, userUuid, totalPrice, expiresAt, programTitle,
    CASE WHEN status = 'PENDING_PAYMENT' THEN 'OPEN' ELSE 'CLOSED' END
FROM nirvana_booking.bookings
ON DUPLICATE KEY UPDATE bookingUuid = paymentTargets.bookingUuid;
