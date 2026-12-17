import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api, { extractErrorMessage } from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { formatDateTime, formatMoney } from '../lib/format';

export default function OrdersPage() {
  const [orders, setOrders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.get('/orders');
      setOrders(res.data);
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to load your orders'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h1>Your orders</h1>
          <p className="muted">Each order moves through inventory reservation, payment and confirmation asynchronously.</p>
        </div>
        <div className="button-row">
          <button type="button" className="btn btn-ghost" onClick={load} disabled={loading}>
            Refresh
          </button>
          <Link className="btn btn-primary" to="/">
            Continue shopping
          </Link>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {loading ? (
        <div className="page-loader">Loading orders…</div>
      ) : orders.length === 0 ? (
        <div className="empty">
          You have not placed any orders yet. <Link to="/">Browse the catalogue</Link>
        </div>
      ) : (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Order</th>
                <th>Status</th>
                <th>Items</th>
                <th>Total</th>
                <th>Placed</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {orders.map((order) => (
                <tr key={order.id}>
                  <td className="mono">{order.orderNumber}</td>
                  <td>
                    <StatusBadge status={order.status} />
                  </td>
                  <td>{order.itemCount}</td>
                  <td className="nowrap">{formatMoney(order.totalAmount, order.currency)}</td>
                  <td className="nowrap muted small">{formatDateTime(order.createdAt)}</td>
                  <td className="nowrap">
                    <Link to={`/orders/${order.id}`}>Details →</Link>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
