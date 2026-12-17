import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import api, { extractErrorMessage } from '../api/client';
import { formatMoney } from '../lib/format';

const MAX_PER_ORDER = 10;

export default function ProductsPage() {
  const [products, setProducts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState('ALL');
  const [quantities, setQuantities] = useState({});
  const [addingId, setAddingId] = useState(null);
  const [notice, setNotice] = useState('');
  const [actionError, setActionError] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.get('/products');
      setProducts(res.data);
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to load products'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const categories = useMemo(
    () => Array.from(new Set(products.map((product) => product.category).filter(Boolean))).sort(),
    [products],
  );

  const filtered = useMemo(() => {
    const term = search.trim().toLowerCase();
    return products.filter((product) => {
      const matchesCategory = category === 'ALL' || product.category === category;
      const matchesSearch =
        !term ||
        product.name.toLowerCase().includes(term) ||
        product.sku.toLowerCase().includes(term);
      return matchesCategory && matchesSearch;
    });
  }, [products, category, search]);

  const quantityFor = (productId) => quantities[productId] ?? 1;

  const handleAdd = async (product) => {
    setNotice('');
    setActionError('');
    setAddingId(product.id);
    const quantity = quantityFor(product.id);
    try {
      const res = await api.post('/cart/items', { productId: product.id, quantity });
      setNotice(`Added ${quantity} × ${product.name} to your cart (${res.data.totalItems} item(s) total).`);
    } catch (err) {
      setActionError(extractErrorMessage(err, 'Unable to add item to cart'));
    } finally {
      setAddingId(null);
    }
  };

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h1>Catalogue</h1>
          <p className="muted">Browse products and add them to your cart. Stock is reserved when you check out.</p>
        </div>
        <Link className="btn btn-primary" to="/cart">
          View cart
        </Link>
      </div>

      {notice && (
        <div className="alert alert-success">
          {notice} <Link to="/cart">Go to cart →</Link>
        </div>
      )}
      {actionError && <div className="alert alert-error">{actionError}</div>}
      {error && <div className="alert alert-error">{error}</div>}

      <div className="toolbar">
        <label className="field field-grow">
          Search
          <input
            type="search"
            placeholder="Search by name or SKU"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
        </label>
        <label className="field field-narrow">
          Category
          <select value={category} onChange={(event) => setCategory(event.target.value)}>
            <option value="ALL">All categories</option>
            {categories.map((name) => (
              <option key={name} value={name}>
                {name}
              </option>
            ))}
          </select>
        </label>
      </div>

      {loading ? (
        <div className="page-loader">Loading products…</div>
      ) : filtered.length === 0 ? (
        <div className="empty">
          {products.length === 0 ? 'No products are available yet.' : 'No products match your filters.'}
        </div>
      ) : (
        <div className="product-grid">
          {filtered.map((product) => {
            const maxQuantity = Math.max(1, Math.min(MAX_PER_ORDER, product.stockQuantity));
            const lowStock = product.inStock && product.stockQuantity <= 5;
            return (
              <article className="card product-card" key={product.id}>
                <div className="product-meta">
                  <span className="badge badge-muted">{product.category || 'General'}</span>
                  <span className="muted small mono">{product.sku}</span>
                </div>
                <h2>{product.name}</h2>
                <p className="muted small product-description">{product.description || 'No description provided.'}</p>
                <div className="product-price">{formatMoney(product.price, 'USD')}</div>
                <div className="product-stock">
                  {!product.inStock ? (
                    <span className="badge badge-danger">Out of stock</span>
                  ) : lowStock ? (
                    <span className="badge badge-warning">Only {product.stockQuantity} left</span>
                  ) : (
                    <span className="badge badge-success">{product.stockQuantity} in stock</span>
                  )}
                </div>
                <div className="product-actions">
                  <select
                    aria-label={`Quantity for ${product.name}`}
                    value={quantityFor(product.id)}
                    disabled={!product.inStock}
                    onChange={(event) =>
                      setQuantities({ ...quantities, [product.id]: Number(event.target.value) })
                    }
                  >
                    {Array.from({ length: maxQuantity }, (_, index) => index + 1).map((value) => (
                      <option key={value} value={value}>
                        {value}
                      </option>
                    ))}
                  </select>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={!product.inStock || addingId === product.id}
                    onClick={() => handleAdd(product)}
                  >
                    {addingId === product.id ? 'Adding…' : 'Add to cart'}
                  </button>
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
