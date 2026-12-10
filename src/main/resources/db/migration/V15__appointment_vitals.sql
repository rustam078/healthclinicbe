-- Optional patient vitals recorded when booking an appointment: weight (kg) and temperature (°F).
ALTER TABLE appointments
    ADD COLUMN weight_kg     NUMERIC(5, 2) CHECK (weight_kg IS NULL OR (weight_kg >= 0.10 AND weight_kg <= 500.00)),
    ADD COLUMN temperature_f NUMERIC(4, 1) CHECK (temperature_f IS NULL OR (temperature_f BETWEEN 80.0 AND 115.0));
