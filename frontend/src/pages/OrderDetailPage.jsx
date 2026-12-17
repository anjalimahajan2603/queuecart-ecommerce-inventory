import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import api, { extractErrorMessage } from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { formatDateTime, formatMoney } from '../lib/format';

const IN_FLIGHT = ['CREATED', 'INVENTORY_RESERVED', 'PAYMENT_PROCESSING'];
const CUSTOMER_CANCELLABLE = ['CREATED', 'INVENTORY_RESERVED'];
const POLL_INTERVAL_MS = 2000;

export default function OrderDetailPage({ adminView = false }) {
  const { orderId } = useParams();
  const navigate = useNavigate();
  const [order, setOrder] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [actionError, setActionError] = useState('');
  const [cancelling, setCancelling] = useState(false);

  const endpoint = `${adminView ? '/admin/orders' : '/orders'}/${orderId}`;

  const load = useCallback(
    async (silent = false) => {
      if (!silent) {
        setLoading(true);
        setError('');
      }
      try {
        const res = await api.get(endpoint);
        setOrder(res.data);
      } catch (err) {
        if (!silent) setError(extractErrorMessage(err, 'Unable to load this order'));
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [endpoint],
  );

  useEffect(() => {
    load();
  }, [load]);

  const status = order?.status;
  useEffect(() => {
    if (!status || !IN_FLIGHT.includes(status)) return undefined;
    const timer = setInterval(() => load(true), POLL_INTERVAL_MS);
    return () => clearInterval(timer);
  }, [status, load]);

  const handleCancel = async () => {
    setActionError('');
    setCancelling(true);
    try {
      const res = await api.post(`/orders/${orderId}/cancel`);
      setOrder(res.data);
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to cancel order'));
    } finally {
      setCancelling(false);
    }
  };

  const backTo = adminView ? '/admin' : '/orders';
  const backLabel = adminView ? '← Back to admin' : '← Back to orders';

  if (loading) {
    return <div className="page-loader">Loading order…</div>;
  }

  if (error || !order) {
    return (
      <div className="page">
        <div className="alert alert-error">{error || 'Order not found'}</div>
        <Link to={backTo}>{backLabel}</Link>
      </div>
    );
  }

  const processing = IN_FLIGHT.includes(order.status);
  const cancellable = !adminView && CUSTOMER_CANCELLABLE.includes(order.status);

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <Link to={backTo} className="small">
            {backLabel}
          </Link>
          <h1 className="mono">{order.orderNumber}</h1>
          <div className="badge-row">
            <StatusBadge status={order.status} />
            <span className="muted small">Placed {formatDateTime(order.createdAt)}</span>
          </div>
        </div>
        <div className="button-row">
          <button type="button" className="btn btn-ghost" onClick={() => load()} disabled={processing && false}>
            Refresh
          </button>
        </div>
      </div>

      {processing && (
        <div className="alert alert-warning">
          Order is being processed by the saga (inventory → payment → confirmation). This page refreshes automatically.
        </div>
      )}
      {order.status === 'PAYMENT_FAILED' && (
        <div className="alert alert-error">The payment for this order failed. It will be cancelled and any reserved stock released.</div>
      )}
      {order.cancelReason && (
        <div className="alert alert-warning">
          <strong>Reason:</strong> {order.cancelReason}
        </div>
      )}
      {actionError && <div className="alert alert-error">{actionError}</div>}

      <div className="grid grid-2 align-start">
        <div className="stack">
          <section className="card">
            <div className="card-head">
              <h2>Items</h2>
              <span className="muted small">{order.items.length} line(s)</span>
            </div>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Product</th>
                    <th>Qty</th>
                    <th>Unit price</th>
                    <th>Subtotal</th>
                  </tr>
                </thead>
                <tbody>
                  {order.items.map((item) => (
                    <tr key={`${item.productId}-${item.sku}`}>
                      <td>
                        <div>{item.productName}</div>
                        <div className="muted small mono">{item.sku}</div>
                      </td>
                      <td>{item.quantity}</td>
                      <td className="nowrap">{formatMoney(item.unitPrice, order.currency)}</td>
                      <td className="nowrap">{formatMoney(item.subtotal, order.currency)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="order-total">
              <span className="muted">Total</span>
              <strong>{formatMoney(order.totalAmount, order.currency)}</strong>
            </div>
          </section>

          <section className="card">
            <div className="card-head">
              <h2>Event timeline</h2>
              <span className="muted small">{order.history.length} transition(s)</span>
            </div>
            {order.history.length === 0 ? (
              <p className="muted">No status changes recorded yet.</p>
            ) : (
              <ol className="timeline">
                {order.history.map((entry, index) => (
                  <li className="timeline-item" key={`${entry.createdAt}-${entry.toStatus}-${index}`}>
                    <span className="timeline-dot" />
                    <div>
                      <div className="badge-row">
                        {entry.fromStatus && (
                          <>
                            <StatusBadge status={entry.fromStatus} />
                            <span className="muted">→</span>
                          </>
                        )}
                        <StatusBadge status={entry.toStatus} />
                      </div>
                      <p className="small">{entry.reason || 'Status changed'}</p>
                      <p className="muted small">{formatDateTime(entry.createdAt)}</p>
                    </div>
                  </li>
                ))}
              </ol>
            )}
          </section>
        </div>

        <div className="stack">
          <section className="card">
            <div className="card-head">
              <h2>Summary</h2>
            </div>
            <dl className="meta meta-vertical">
              <dt>Total</dt>
              <dd>{formatMoney(order.totalAmount, order.currency)}</dd>
              <dt>Customer</dt>
              <dd>
                {order.customerName}
                <div className="muted small">{order.customerEmail}</div>
              </dd>
              <dt>Ship to</dt>
              <dd>{order.shippingAddress}</dd>
              <dt>Placed</dt>
              <dd>{formatDateTime(order.createdAt)}</dd>
              <dt>Last update</dt>
              <dd>{formatDateTime(order.updatedAt)}</dd>
            </dl>
          </section>

          <section className="card">
            <div className="card-head">
              <h2>Payment</h2>
            </div>
            {order.payment ? (
              <dl className="meta meta-vertical">
                <dt>Status</dt>
                <dd>
                  <StatusBadge status={order.payment.status} />
                </dd>
                <dt>Amount</dt>
                <dd>{formatMoney(order.payment.amount, order.payment.currency)}</dd>
                <dt>Provider reference</dt>
                <dd className="mono">{order.payment.providerReference || '—'}</dd>
                {order.payment.failureReason && (
                  <>
                    <dt>Failure reason</dt>
                    <dd>{order.payment.failureReason}</dd>
                  </>
                )}
                <dt>Updated</dt>
                <dd>{formatDateTime(order.payment.updatedAt)}</dd>
              </dl>
            ) : (
              <p className="muted">No payment attempt yet. Payment is initiated after inventory is reserved.</p>
            )}
          </section>

          {cancellable && (
            <section className="card">
              <h2>Need to change your mind?</h2>
              <p className="muted small">
                You can cancel while the order is still being prepared. Reserved stock is released automatically.
              </p>
              <button
                type="button"
                className="btn btn-danger btn-block"
                onClick={handleCancel}
                disabled={cancelling}
              >
                {cancelling ? 'Cancelling…' : 'Cancel order'}
              </button>
            </section>
          )}
        </div>
      </div>
    </div>
  );
}
