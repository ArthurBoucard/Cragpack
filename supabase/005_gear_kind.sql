-- Cragpack · gear kinds (Direction C quick-add). Run after 004_conflicts.sql. Safe to re-run.
--
-- What an item is (CrashPad, Brush, ... or Other), so the gear board can show its icon. Free text on purpose:
-- the app reads a kind it doesn't know, or none, as Other, so older and newer apps can share a trip.

alter table gear_item add column if not exists kind text;
