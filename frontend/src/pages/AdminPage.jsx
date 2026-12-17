import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api, { extractErrorMessage } from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { formatDateTime, formatMoney } from '../lib/format';

const EMPTY_PRODUCT = {
  sku: '',
  name: '',
  description: '',
  category: '',
  price: '',
  stockQuantity: '',
  active: true,
};

const TABS = [
  { id: 'overview', label: 'Overview' },
  { id: 'orders', label: 'Orders' },
  { id: 'products', label: 'Products' },
  { id: 'dead-letters', label: 'Dead letters' },
];

export default function AdminPage() {
  const [tab, setTab] = useState('overview');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const [stats, setStats] = useState(null);
  const [orders, setOrders] = useState([]);
  const [products, setProducts] = useState([]);
  const [deadLetters, setDeadLetters] = useState([]);

  const [orderBusyId, setOrderBusyId] = useState(null);
  const [stockDrafts, setStockDrafts] = useState({});
  const [stockBusyId, setStockBusyId] = useState(null);
  const [productForm, setProductForm] = useState(null);
  const [editingId, setEditingId] = useState(null);
  const [savingProduct, setSavingProduct] = useState(false);
  const [formError, setFormError] = useState('');

  const loadTab = useCallback(async (target = tab) => {
    setLoading(true);
    setError('');
    try {
      if (target === 'overview') {
        const res = await api.get('/admin/stats');
        setStats(res.data);
      } else if (target === 'orders') {
        const res = await api.get('/admin/orders');
        setOrders(res.data);
      } else if (target === 'products') {
        const res = await api.get('/admin/products');
        setProducts(res.data);
        setStockDrafts({});
      } else if (target === 'dead-letters') {
        const res = await api.get('/admin/dead-letters');
        setDeadLetters(res.data);
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to load admin data'));
    } finally {
      setLoading(false);
    }
  }, [tab]);

  useEffect(() => {
    setNotice('');
    loadTab(tab);
  }, [tab, loadTab]);

  const updateOrderStatus = async (order, status) => {
    setError('');
    setNotice('');
    setOrderBusyId(order.id);
    try {
      await api.patch(`/admin/orders/${order.id}/status`, { status });
      setNotice(`Order ${order.orderNumber} marked ${status}.`);
      await loadTab('orders');
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to update order status'));
    } finally {
      setOrderBusyId(null);
    }
  };

  const saveStock = async (product) => {
    const raw = stockDrafts[product.id] ?? product.stockQuantity;
    const quantity = Number(raw);
    if (!Number.isInteger(quantity) || quantity < 0) {
      setError('Stock must be a non-negative whole number');
      return;
    }
    setError('');
    setNotice('');
    setStockBusyId(product.id);
    try {
      const res = await api.patch(`/admin/products/${product.id}/stock`, { stockQuantity: quantity });
      setProducts((current) => current.map((item) => (item.id === product.id ? res.data : item)));
      setStockDrafts((current) => {
        const next = { ...current };
        delete next[product.id];
        return next;
      });
      setNotice(`Stock for ${product.name} set to ${res.data.stockQuantity}.`);
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to update stock'));
    } finally {
      setStockBusyId(null);
    }
  };

  const startCreate = () => {
    setFormError('');
    setEditingId(null);
    setProductForm({ ...EMPTY_PRODUCT });
  };

  const startEdit = (product) => {
    setFormError('');
    setEditingId(product.id);
    setProductForm({
      sku: product.sku,
      name: product.name,
      description: product.description || '',
      category: product.category || '',
      price: String(product.price),
      stockQuantity: String(product.stockQuantity),
      active: product.active,
    });
  };

  const handleProductSubmit = async (event) => {
    event.preventDefault();
    setFormError('');
    setNotice('');
    setSavingProduct(true);
    const payload = {
      sku: productForm.sku.trim(),
      name: productForm.name.trim(),
      description: productForm.description.trim() || null,
      category: productForm.category.trim() || null,
      price: Number(productForm.price),
      stockQuantity: Number(productForm.stockQuantity),
      active: productForm.active,
    };
    try {
      if (editingId) {
        const res = await api.put(`/admin/products/${editingId}`, payload);
        setNotice(`Product ${res.data.name} updated.`);
      } else {
        const res = await api.post('/admin/products', payload);
        setNotice(`Product ${res.data.name} created.`);
      }
      setEditingId(null);
      setProductForm(null);
      await loadTab('products');
    } catch (err) {
      setFormError(extractErrorMessage(err, 'Unable to save product'));
    } finally {
      setSavingProduct(false);
    }
  };

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h1>Admin console</h1>
          <p className="muted">Catalogue, order fulfilment and event pipeline health.</p>
        </div>
        <button type="button" className="btn btn-ghost" onClick={() => loadTab(tab)} disabled={loading}>
          Refresh
        </button>
      </div>

      <div className="tabs">
        {TABS.map((item) => (
          <button
            key={item.id}
            type="button"
            className={`tab ${tab === item.id ? 'tab-active' : ''}`}
            onClick={() => setTab(item.id)}
          >
            {item.label}
          </button>
        ))}
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {notice && tab !== 'overview' && <div className="alert alert-success">{notice}</div>}

      {loading ? (
        <div className="page-loader">Loading…</div>
      ) : (
        <>
          {tab === 'overview' && stats && (
            <>
              <div className="stat-grid">
                <div className="card stat-card">
                  <span className="muted small">Paid revenue</span>
                  <strong>{formatMoney(stats.paidRevenue, 'USD')}</strong>
                  <span className="muted small">Confirmed, shipped and delivered orders</span>
                </div>
                <div className="card stat-card">
                  <span className="muted small">Orders</span>
                  <strong>{stats.totalOrders}</strong>
                  <span className="muted small">Across all customers</span>
                </div>
                <div className="card stat-card">
                  <span className="muted small">Customers</span>
                  <strong>{stats.totalUsers}</strong>
                  <span className="muted small">Registered accounts</span>
                </div>
                <div className="card stat-card">
                  <span className="muted small">Products</span>
                  <strong>
                    {stats.activeProducts} / {stats.totalProducts}
                  </strong>
                  <span className="muted small">{stats.lowStockProducts} active product(s) low on stock (≤ 5)</span>
                </div>
                <div className="card stat-card">
                  <span className="muted small">Pending outbox events</span>
                  <strong>{stats.pendingOutboxEvents}</strong>
                  <span className="muted small">Waiting to be published to Kafka</span>
                </div>
                <div className="card stat-card">
                  <span className="muted small">Dead-letter events</span>
                  <strong>{stats.deadLetterEvents}</strong>
                  <span className="muted small">Records that exhausted consumer retries</span>
                </div>
              </div>

              <div className="card">
                <div className="card-head">
                  <h2>Orders by status</h2>
                </div>
                <div className="badge-row">
                  {Object.entries(stats.ordersByStatus).map(([status, count]) => (
                    <span className="status-count" key={status}>
                      <StatusBadge status={status} />
                      <span className="muted small">{count}</span>
                    </span>
                  ))}
                </div>
              </div>
            </>
          )}

          {tab === 'orders' && (
            <div className="table-wrap card">
              {orders.length === 0 ? (
                <div className="empty">No orders have been placed yet.</div>
              ) : (
                <table className="table">
                  <thead>
                    <tr>
                      <th>Order</th>
                      <th>Customer</th>
                      <th>Status</th>
                      <th>Items</th>
                      <th>Total</th>
                      <th>Placed</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {orders.map((order) => {
                      const busy = orderBusyId === order.id;
                      return (
                        <tr key={order.id}>
                          <td className="mono">{order.orderNumber}</td>
                          <td>
                            <div>{order.customerName}</div>
                            <div className="muted small">{order.customerEmail}</div>
                          </td>
                          <td>
                            <StatusBadge status={order.status} />
                          </td>
                          <td>{order.itemCount}</td>
                          <td className="nowrap">{formatMoney(order.totalAmount, order.currency)}</td>
                          <td className="nowrap muted small">{formatDateTime(order.createdAt)}</td>
                          <td>
                            <div className="button-row">
                              <Link className="btn btn-ghost btn-sm" to={`/admin/orders/${order.id}`}>
                                View
                              </Link>
                              {order.status === 'CONFIRMED' && (
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={busy}
                                  onClick={() => updateOrderStatus(order, 'SHIPPED')}
                                >
                                  {busy ? '…' : 'Mark shipped'}
                                </button>
                              )}
                              {order.status === 'SHIPPED' && (
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={busy}
                                  onClick={() => updateOrderStatus(order, 'DELIVERED')}
                                >
                                  {busy ? '…' : 'Mark delivered'}
                                </button>
                              )}
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              )}
            </div>
          )}

          {tab === 'products' && (
            <div className={productForm ? 'grid grid-2 align-start' : ''}>
              <div className="table-wrap card">
                <div className="card-head card-head-pad">
                  <h2>Products</h2>
                  {!productForm && (
                    <button type="button" className="btn btn-primary btn-sm" onClick={startCreate}>
                      New product
                    </button>
                  )}
                </div>
                {products.length === 0 ? (
                  <div className="empty">No products yet. Create the first one.</div>
                ) : (
                  <table className="table">
                    <thead>
                      <tr>
                        <th>Product</th>
                        <th>Category</th>
                        <th>Price</th>
                        <th>Stock</th>
                        <th>Status</th>
                        <th />
                      </tr>
                    </thead>
                    <tbody>
                      {products.map((product) => {
                        const stockBusy = stockBusyId === product.id;
                        const draft = stockDrafts[product.id] ?? product.stockQuantity;
                        return (
                          <tr key={product.id}>
                            <td>
                              <div>{product.name}</div>
                              <div className="muted small mono">{product.sku}</div>
                            </td>
                            <td>{product.category || '—'}</td>
                            <td className="nowrap">{formatMoney(product.price, 'USD')}</td>
                            <td>
                              <div className="stock-editor">
                                <input
                                  type="number"
                                  min="0"
                                  step="1"
                                  aria-label={`Stock for ${product.name}`}
                                  value={draft}
                                  onChange={(event) =>
                                    setStockDrafts({ ...stockDrafts, [product.id]: event.target.value })
                                  }
                                />
                                <button
                                  type="button"
                                  className="btn btn-ghost btn-sm"
                                  disabled={stockBusy || String(draft) === String(product.stockQuantity)}
                                  onClick={() => saveStock(product)}
                                >
                                  {stockBusy ? '…' : 'Save'}
                                </button>
                              </div>
                            </td>
                            <td>
                              {product.active ? (
                                <span className="badge badge-success">Active</span>
                              ) : (
                                <span className="badge badge-muted">Hidden</span>
                              )}
                            </td>
                            <td>
                              <button type="button" className="btn btn-ghost btn-sm" onClick={() => startEdit(product)}>
                                Edit
                              </button>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                )}
              </div>

              {productForm && (
                <form className="card form-card" onSubmit={handleProductSubmit}>
                  <div className="card-head">
                    <h2>{editingId ? 'Edit product' : 'New product'}</h2>
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm"
                      onClick={() => {
                        setProductForm(null);
                        setEditingId(null);
                        setFormError('');
                      }}
                    >
                      Close
                    </button>
                  </div>
                  {formError && <div className="alert alert-error">{formError}</div>}
                  <label className="field">
                    SKU
                    <input
                      type="text"
                      required
                      maxLength={64}
                      pattern="[A-Za-z0-9_\-]+"
                      placeholder="SKU-KEYB-001"
                      value={productForm.sku}
                      onChange={(event) => setProductForm({ ...productForm, sku: event.target.value })}
                    />
                  </label>
                  <label className="field">
                    Name
                    <input
                      type="text"
                      required
                      maxLength={200}
                      value={productForm.name}
                      onChange={(event) => setProductForm({ ...productForm, name: event.target.value })}
                    />
                  </label>
                  <label className="field">
                    Description
                    <textarea
                      rows={3}
                      maxLength={2000}
                      value={productForm.description}
                      onChange={(event) => setProductForm({ ...productForm, description: event.target.value })}
                    />
                  </label>
                  <div className="form-row">
                    <label className="field">
                      Category
                      <input
                        type="text"
                        maxLength={100}
                        value={productForm.category}
                        onChange={(event) => setProductForm({ ...productForm, category: event.target.value })}
                      />
                    </label>
                    <label className="field">
                      Price (USD)
                      <input
                        type="number"
                        required
                        min="0.01"
                        step="0.01"
                        value={productForm.price}
                        onChange={(event) => setProductForm({ ...productForm, price: event.target.value })}
                      />
                    </label>
                    <label className="field">
                      Stock
                      <input
                        type="number"
                        required
                        min="0"
                        step="1"
                        value={productForm.stockQuantity}
                        onChange={(event) => setProductForm({ ...productForm, stockQuantity: event.target.value })}
                      />
                    </label>
                  </div>
                  <label className="checkbox-field">
                    <input
                      type="checkbox"
                      checked={productForm.active}
                      onChange={(event) => setProductForm({ ...productForm, active: event.target.checked })}
                    />
                    Active (visible in the shop)
                  </label>
                  <button type="submit" className="btn btn-primary btn-block" disabled={savingProduct}>
                    {savingProduct ? 'Saving…' : editingId ? 'Save changes' : 'Create product'}
                  </button>
                </form>
              )}
            </div>
          )}

          {tab === 'dead-letters' && (
            <div className="stack">
              {deadLetters.length === 0 ? (
                <div className="empty">No dead-lettered events. Consumers are healthy.</div>
              ) : (
                deadLetters.map((entry) => (
                  <section className="card" key={entry.id}>
                    <div className="card-head">
                      <h2 className="mono">{entry.originalTopic || entry.topic}</h2>
                      <span className="muted small">{formatDateTime(entry.receivedAt)}</span>
                    </div>
                    <dl className="meta meta-vertical">
                      <dt>Consumer group</dt>
                      <dd className="mono">{entry.consumerGroup || '—'}</dd>
                      <dt>Message key</dt>
                      <dd className="mono">{entry.messageKey || '—'}</dd>
                      <dt>Error</dt>
                      <dd>{entry.errorMessage || 'Unknown error'}</dd>
                    </dl>
                    {entry.payload && <pre className="payload mono small">{entry.payload}</pre>}
                  </section>
                ))
              )}
            </div>
          )}
        </>
      )}
    </div>
  );
}
