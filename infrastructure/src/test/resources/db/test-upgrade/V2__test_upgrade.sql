-- Test-only migration (never shipped): stands for a future schema upgrade, so tests can check
-- that the history is backed up before it is applied (ADR 0016).
ALTER TABLE artist ADD COLUMN test_note TEXT;
