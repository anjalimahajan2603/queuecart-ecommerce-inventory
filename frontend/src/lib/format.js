export function formatMoney(amount, currency = 'USD') {
  const value = Number(amount ?? 0);
  try {
    return new Intl.NumberFormat(undefined, { style: 'currency', currency }).format(value);
  } catch {
    return `${value.toFixed(2)} ${currency}`;
  }
}

export function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString();
}

export function shortId(value, length = 8) {
  if (!value) return '—';
  return value.length > length ? `${value.slice(0, length)}…` : value;
}
