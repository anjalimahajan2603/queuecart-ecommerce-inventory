export default function StatusBadge({ status }) {
  const tone = {
    CREATED: 'info',
    INVENTORY_RESERVED: 'info',
    PAYMENT_PROCESSING: 'warning',
    CONFIRMED: 'success',
    PAYMENT_FAILED: 'danger',
    CANCELLED: 'muted',
    SHIPPED: 'info',
    DELIVERED: 'success',
    PAID: 'success',
    FAILED: 'danger',
    PROCESSING: 'warning',
    RESERVED: 'info',
    RELEASED: 'muted',
    REJECTED: 'danger',
    ADMIN: 'info',
    CUSTOMER: 'muted',
  }[status] || 'muted';

  return <span className={`badge badge-${tone}`}>{String(status || '—').replaceAll('_', ' ')}</span>;
}
