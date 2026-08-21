import { addDays, format, isValid, parse } from "date-fns";

const DATE_KEY_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

/** Formats a Date using local calendar fields so date-only values do not shift across timezones. */
export function toDateKey(date: Date): string {
  return format(date, "yyyy-MM-dd");
}

/** Alias for the date input representation used by HTML date controls. */
export function toDateInputValue(date: Date = new Date()): string {
  return toDateKey(date);
}

/** Parses a YYYY-MM-DD value as a local calendar date, rejecting impossible dates. */
export function parseDateKey(value: string): Date {
  if (!DATE_KEY_PATTERN.test(value)) throw new RangeError(`Invalid date key: ${value}`);
  const date = parse(value, "yyyy-MM-dd", new Date());
  if (!isValid(date) || toDateKey(date) !== value) throw new RangeError(`Invalid date key: ${value}`);
  return date;
}

/** Moves a date-only key by a number of calendar days. */
export function shiftDateKey(value: string, amount: number): string {
  const date = parseDateKey(value);
  return toDateKey(addDays(date, amount));
}

/** Returns the YYYY-MM month key for a local calendar date. */
export function monthKey(date: Date = new Date()): string {
  return format(date, "yyyy-MM");
}
