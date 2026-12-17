import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import api, { extractErrorMessage } from '../api/client';
import { formatMoney } from '../lib/format';

const MAX_QUANTITY_PER_ITEM = 100;

function newIdempotencyKey() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `chk-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

export default function CartPage() {
  const navigate = useNavigate();
  const [cart, setCart] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [actionError, setActionError] = useState('');
  const [busyItemId, setBusyItemId] = useState(null);
  const [clearing, setClearing] = useState(false);
  const [shippingAddress, setShippingAddress] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const checkoutKeyRef = useRef(newIdempotencyKey());

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.get('/cart');
      setCart(res.data);
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to load your cart'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const resetCheckoutKey = () => {
    checkoutKeyRef.current = newIdempotencyKey();
  };

  const updateQuantity = async (item, quantity) => {
    if (quantity < 1 || quantity > MAX_QUANTITY_PER_ITEM || busyItemId) return;
    setActionError('');
    setBusyItemId(item.id);
    try {
      const res = await api.patch(`/cart/items/${item.id}`, { quantity });
      setCart(res.data);
      resetCheckoutKey();
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to update item'));
    } finally {
      setBusyItemId(null);
    }
  };

  const removeItem = async (item) => {
    setActionError('');
    setBusyItemId(item.id);
    try {
      const res = await api.delete(`/cart/items/${item.id}`);
      setCart(res.data);
      resetCheckoutKey();
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to remove item'));
    } finally {
      setBusyItemId(null);
    }
  };

  const clearCart = async () => {
    setActionError('');
    setClearing(true);
    try {
      const res = await api.delete('/cart');
      setCart(res.data);
      resetCheckoutKey();
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to clear cart'));
    } finally {
      setClearing(false);
    }
  };

  const handleCheckout = async (event) => {
    event.preventDefault();
    if (!cart || cart.items.length === 0) return;
    setActionError('');
    setSubmitting(true);
    try {
      const res = await api.post(
        '/orders',
        { shippingAddress: shippingAddress.trim() },
        { headers: { 'Idempotency-Key': checkoutKeyRef.current } },
      );
      resetCheckoutKey();
      navigate(`/orders/${res.data.id}`);
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to place your order'));
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return <div className="page-loader">Loading cart…</div>;
  }

  if (error || !cart) {
    return (
      <div className="page">
        <div className="alert alert-error">{error || 'Unable to load your cart'}</div>
        <Link to="/">← Back to catalogue</Link>
      </div>
    );
  }

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h1>Your cart</h1>
          <p className="muted">
            {cart.totalItems} item(s) · {formatMoney(cart.totalAmount, cart.currency)}
          </p>
        </div>
        <div className="button-row">
          {cart.items.length > 0 && (
            <button type="button" className="btn btn-ghost" onClick={clearCart} disabled={clearing}>
              {clearing ? 'Clearing…' : 'Clear cart'}
            </button>
          )}
          <Link className="btn btn-primary" to="/">
            Continue shopping
          </Link>
        </div>
      </div>

      {actionError && <div className="alert alert-error">{actionError}</div>}

      {cart.items.length === 0 ? (
        <div className="empty">
          Your cart is empty. <Link to="/">Browse the catalogue</Link>
        </div>
      ) : (
        <div className="grid grid-2 align-start">
          <section className="card">
            <div className="card-head">
              <h2>Items</h2>
              <span className="muted small">{cart.items.length} product(s)</span>
            </div>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Product</th>
                    <th>Quantity</th>
                    <th>Line total</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {cart.items.map((item) => {
                    const busy = busyItemId === item.id;
                    const atMax = item.quantity >= Math.min(MAX_QUANTITY_PER_ITEM, item.stockAvailable);
                    return (
                      <tr key={item.id}>
                        <td>
                          <div>{item.name}</div>
                          <div className="muted small mono">
                            {item.sku} · {formatMoney(item.unitPrice, cart.currency)} each
                          </div>
                          {!item.active ? (
                            <span className="badge badge-danger">Unavailable</span>
                          ) : item.quantity > item.stockAvailable ? (
                            <span className="badge badge-warning">Only {item.stockAvailable} in stock</span>
                          ) : null}
                        </td>
                        <td>
                          <div className="qty-control">
                            <button
                              type="button"
                              aria-label="Decrease quantity"
                              disabled={busy || item.quantity <= 1}
                              onClick={() => updateQuantity(item, item.quantity - 1)}
                            >
                              −
                            </button>
                            <span>{item.quantity}</span>
                            <button
                              type="button"
                              aria-label="Increase quantity"
                              disabled={busy || atMax}
                              onClick={() => updateQuantity(item, item.quantity + 1)}
                            >
                              +
                            </button>
                          </div>
                        </td>
                        <td className="nowrap">{formatMoney(item.lineTotal, cart.currency)}</td>
                        <td className="nowrap">
                          <button
                            type="button"
                            className="btn btn-ghost btn-sm"
                            disabled={busy}
                            onClick={() => removeItem(item)}
                          >
                            {busy ? '…' : 'Remove'}
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
            <div className="order-total">
              <span className="muted">Total</span>
              <strong>{formatMoney(cart.totalAmount, cart.currency)}</strong>
            </div>
          </section>

          <form className="card form-card" onSubmit={handleCheckout}>
            <div className="card-head">
              <h2>Checkout</h2>
            </div>
            <p className="muted small">
              Placing an order creates it instantly as <span className="mono">CREATED</span>. Inventory reservation and
              payment then run asynchronously as Kafka events.
            </p>
            <label className="field">
              Shipping address
              <textarea
                required
                rows={4}
                maxLength={500}
                placeholder="Street, city, postal code, country"
                value={shippingAddress}
                onChange={(event) => setShippingAddress(event.target.value)}
              />
            </label>
            <button type="submit" className="btn btn-primary btn-block" disabled={submitting}>
              {submitting ? 'Placing order…' : `Place order · ${formatMoney(cart.totalAmount, cart.currency)}`}
            </button>
            <p className="muted small">
              Checkout is idempotent: retries and double clicks reuse the same <span className="mono">Idempotency-Key</span>{' '}
              and never create duplicate orders.
            </p>
          </form>
        </div>
      )}
    </div>
  );
}
