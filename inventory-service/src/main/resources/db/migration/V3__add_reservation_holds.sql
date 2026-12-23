-- Existing rows were never holds, so they become confirmed reservations.
ALTER TABLE reservations ADD COLUMN status VARCHAR(255);
ALTER TABLE reservations ADD COLUMN expires_at TIMESTAMP(6) WITH TIME ZONE;
UPDATE reservations SET status = 'CONFIRMED';
ALTER TABLE reservations ALTER COLUMN status SET NOT NULL;
