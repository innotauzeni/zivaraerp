import { Pipe, PipeTransform } from '@angular/core';

/** Shared formatting helpers + pipes so every page formats money, time and dates the same way. */

export function formatMoney(value: number | null | undefined, currency = 'USD'): string {
  const n = Number(value ?? 0);
  return new Intl.NumberFormat('en-US', { style: 'currency', currency, maximumFractionDigits: 2 }).format(n);
}

export function formatDuration(seconds: number | null | undefined): string {
  const s = Math.max(0, Math.round(seconds ?? 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60);
  if (h) return `${h}h ${m}m`;
  if (m) return `${m}m`;
  return `${s}s`;
}

export function initials(name: string | null | undefined): string {
  return (name ?? '?').split(/\s+/).filter(Boolean).slice(0, 2).map(p => p[0]!.toUpperCase()).join('');
}

export function timeAgo(iso: string | null | undefined): string {
  if (!iso) return '—';
  const diff = (Date.now() - new Date(iso).getTime()) / 1000;
  if (diff < 60) return 'just now';
  const units: [number, string][] = [[60, 'minute'], [3600, 'hour'], [86400, 'day'], [604800, 'week'], [2629800, 'month'], [31557600, 'year']];
  let i = units.length - 1;
  while (i > 0 && diff < units[i][0]) i--;
  const v = Math.floor(diff / units[i][0]);
  return `${v} ${units[i][1]}${v === 1 ? '' : 's'} ago`;
}

export function monthLabel(yyyyMm: string): string {
  const [y, m] = yyyyMm.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleString('en-US', { month: 'short' });
}

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(value: number | null | undefined, currency = 'USD') { return formatMoney(value, currency); }
}

@Pipe({ name: 'duration' })
export class DurationPipe implements PipeTransform {
  transform(value: number | null | undefined) { return formatDuration(value); }
}

@Pipe({ name: 'ago' })
export class AgoPipe implements PipeTransform {
  transform(value: string | null | undefined) { return timeAgo(value); }
}

@Pipe({ name: 'initials' })
export class InitialsPipe implements PipeTransform {
  transform(value: string | null | undefined) { return initials(value); }
}

/** BEGINNER -> Beginner, ALL_LEVELS -> All levels */
@Pipe({ name: 'level' })
export class LevelPipe implements PipeTransform {
  transform(value: string | null | undefined) {
    const s = (value ?? '').replace(/_/g, ' ').toLowerCase();
    return s.charAt(0).toUpperCase() + s.slice(1);
  }
}

/** Maps any status string from the API to a badge colour class. */
@Pipe({ name: 'tone' })
export class TonePipe implements PipeTransform {
  private static readonly MAP: Record<string, string> = {
    PAID: 'success', PUBLISHED: 'success', ACTIVE: 'success', AVAILABLE: 'success', USABLE: 'success', COMPLETED: 'success',
    PENDING: 'warning', DRAFT: 'warning', PAID_OUT: 'info', GRANT: 'info', FREE: 'primary', PURCHASE: 'primary',
    FAILED: 'danger', CANCELLED: 'danger', DISABLED: 'danger', REVERSED: 'danger', REFUNDED: 'danger',
  };
  transform(status: string | null | undefined) { return TonePipe.MAP[status ?? ''] ?? ''; }
}

export const FORMAT_PIPES = [MoneyPipe, DurationPipe, AgoPipe, InitialsPipe, TonePipe, LevelPipe] as const;
