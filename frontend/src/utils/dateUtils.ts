/**
 * Utility functions for parsing and formatting dates from backend responses.
 * Supports ISO-8601 strings, Jackson LocalDateTime arrays [YYYY, MM, DD, HH, mm, ss],
 * and numeric timestamps.
 */

export function parseCreatedAt(value: string | number[] | null | undefined): Date {
  if (!value) {
    return new Date();
  }

  // Handle Jackson array serialization: [year, month, day, hour, minute, second, nano]
  // Note: Java month is 1-indexed, JavaScript month is 0-indexed.
  if (Array.isArray(value)) {
    const year = value[0] ?? new Date().getFullYear();
    const month = (value[1] ?? 1) - 1;
    const day = value[2] ?? 1;
    const hour = value[3] ?? 0;
    const minute = value[4] ?? 0;
    const second = value[5] ?? 0;
    const millisecond = Math.floor((value[6] ?? 0) / 1_000_000);
    return new Date(year, month, day, hour, minute, second, millisecond);
  }

  const parsed = new Date(value);
  if (isNaN(parsed.getTime())) {
    return new Date();
  }

  return parsed;
}

export function formatDate(value: string | number[] | null | undefined): string {
  try {
    const date = parseCreatedAt(value);
    return date.toLocaleDateString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric',
    });
  } catch {
    return 'N/A';
  }
}

export function formatDateTime(value: string | number[] | null | undefined): string {
  try {
    const date = parseCreatedAt(value);
    return date.toLocaleString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  } catch {
    return 'N/A';
  }
}
