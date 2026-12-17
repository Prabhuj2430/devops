import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ArrowDown, ArrowLeft, ArrowRight, Check, ChevronDown, CircleUserRound, Heart,
  Leaf, LoaderCircle, LockKeyhole, Menu, PackageCheck, Plus, Search, ShoppingBag,
  Sparkles, X,
} from 'lucide-react';
import { api, authStorage } from './api';
import type { Cart, Order, Product } from './types';

type Notice = { kind: 'success' | 'error' | 'info'; text: string };
type AuthMode = 'login' | 'register';
type View = 'shop' | 'orders';

const money = (amount: number) => new Intl.NumberFormat('en-US', {
  style: 'currency', currency: 'USD',
}).format(amount);

const productArt: Record<string, string> = {
  Home: '🏺', Kitchen: '☕', Wellness: '🧼', Outdoors: '🌿',
  Accessories: '👜', Stationery: '📓', Everyday: '✨',
};

function ProductArt({ product }: { product: Product }) {
  const [failed, setFailed] = useState(false);
  const isImage = !failed && /^(https?:|\/)/i.test(product.image);
  const symbol = product.image && !isImage ? product.image : productArt[product.category] ?? '✳️';
  return (
    <div className={`product-art${isImage ? ' has-image' : ''}`} aria-hidden="true">
      {isImage
        ? <img src={product.image} alt="" loading="lazy" onError={() => setFailed(true)} />
        : <span>{symbol}</span>}
      <span className="art-shine"><Sparkles size={16} /></span>
    </div>
  );
}

function App() {
  const [products, setProducts] = useState<Product[]>([]);
  const [productsLoading, setProductsLoading] = useState(true);
  const [productsError, setProductsError] = useState('');
  const [cart, setCart] = useState<Cart>({ items: [], total: 0 });
  const [cartLoading, setCartLoading] = useState(false);
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState('All finds');
  const [view, setView] = useState<View>('shop');
  const [cartOpen, setCartOpen] = useState(false);
  const [authOpen, setAuthOpen] = useState(false);
  const [authMode, setAuthMode] = useState<AuthMode>('login');
  const [email, setEmail] = useState(authStorage.getEmail() ?? '');
  const [notice, setNotice] = useState<Notice | null>(null);
  const [busy, setBusy] = useState(false);
  const [orders, setOrders] = useState<Order[]>([]);
  const [ordersLoading, setOrdersLoading] = useState(false);
  const [ordersError, setOrdersError] = useState('');
  const [confirmation, setConfirmation] = useState<Order | null>(null);
  const [mobileMenu, setMobileMenu] = useState(false);

  const signedIn = Boolean(authStorage.getToken());

  const loadProducts = useCallback(async () => {
    setProductsLoading(true);
    setProductsError('');
    try {
      setProducts(await api.products());
    } catch (error) {
      setProductsError(error instanceof Error ? error.message : 'Products could not be loaded.');
    } finally {
      setProductsLoading(false);
    }
  }, []);

  const loadCart = useCallback(async () => {
    if (!authStorage.getToken()) {
      setCart({ items: [], total: 0 });
      return;
    }
    setCartLoading(true);
    try {
      setCart(await api.cart());
    } catch (error) {
      setNotice({ kind: 'error', text: error instanceof Error ? error.message : 'Your bag could not be loaded.' });
    } finally {
      setCartLoading(false);
    }
  }, []);

  useEffect(() => { void loadProducts(); }, [loadProducts]);

  useEffect(() => {
    const handleUnauthorized = () => {
      setEmail('');
      setCart({ items: [], total: 0 });
      setAuthMode('login');
      setAuthOpen(true);
      setNotice({ kind: 'info', text: 'Your session has ended. Sign in again to continue.' });
    };
    window.addEventListener('northstar:unauthorized', handleUnauthorized);
    return () => window.removeEventListener('northstar:unauthorized', handleUnauthorized);
  }, []);

  useEffect(() => {
    if (signedIn) void loadCart();
  }, [signedIn, loadCart]);

  const categories = useMemo(
    () => ['All finds', ...new Set(products.map((product) => product.category).filter(Boolean))],
    [products],
  );
  const filteredProducts = useMemo(() => {
    const query = search.trim().toLowerCase();
    return products.filter((product) => {
      const inCategory = category === 'All finds' || product.category === category;
      const inSearch = !query || `${product.name} ${product.description} ${product.category}`.toLowerCase().includes(query);
      return inCategory && inSearch;
    });
  }, [products, category, search]);
  const itemCount = cart.items.reduce((sum, item) => sum + item.quantity, 0);

  function requireSignIn() {
    if (authStorage.getToken()) return true;
    setAuthMode('login');
    setAuthOpen(true);
    setNotice({ kind: 'info', text: 'Sign in or create an account to keep your bag and orders together.' });
    return false;
  }

  async function addItem(product: Product) {
    if (!requireSignIn()) return;
    setBusy(true);
    setNotice(null);
    try {
      await api.addToCart(product.id);
      await loadCart();
      setNotice({ kind: 'success', text: `${product.name} added to your bag.` });
    } catch (error) {
      setNotice({ kind: 'error', text: error instanceof Error ? error.message : 'Could not add that item.' });
    } finally {
      setBusy(false);
    }
  }

  async function removeItem(productId: string) {
    setBusy(true);
    try {
      await api.removeFromCart(productId);
      await loadCart();
    } catch (error) {
      setNotice({ kind: 'error', text: error instanceof Error ? error.message : 'Could not update your bag.' });
    } finally {
      setBusy(false);
    }
  }

  async function authenticate(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const password = String(data.get('password') ?? '');
    setBusy(true);
    setNotice(null);
    try {
      const result = await api.authenticate(authMode, String(data.get('email') ?? '').trim(), password);
      authStorage.set(result.token, result.email);
      setEmail(result.email);
      setAuthOpen(false);
      setNotice({ kind: 'success', text: authMode === 'register' ? 'Your account is ready. Welcome in!' : 'You’re signed in. Welcome back!' });
      await loadCart();
    } catch (error) {
      setNotice({ kind: 'error', text: error instanceof Error ? error.message : 'We couldn’t sign you in.' });
    } finally {
      setBusy(false);
    }
  }

  async function signOut() {
    authStorage.clear();
    setEmail('');
    setCart({ items: [], total: 0 });
    setView('shop');
    setMobileMenu(false);
    setNotice({ kind: 'success', text: 'You’ve been signed out.' });
  }

  async function showOrders() {
    if (!requireSignIn()) return;
    setView('orders');
    setOrdersLoading(true);
    setOrdersError('');
    setConfirmation(null);
    try {
      setOrders(await api.orders());
    } catch (error) {
      setOrdersError(error instanceof Error ? error.message : 'Your orders could not be loaded.');
    } finally {
      setOrdersLoading(false);
    }
  }

  async function checkout(paymentMethod: 'DEMO_APPROVED' | 'DEMO_DECLINED') {
    setBusy(true);
    setNotice(null);
    try {
      const order = await api.checkout(paymentMethod);
      setConfirmation(order);
      if (order.status === 'PAID') {
        await loadCart();
      } else {
        setNotice({ kind: 'error', text: 'Demo payment declined. Your bag is still here—choose the approved simulation to complete the order.' });
      }
    } catch (error) {
      setNotice({ kind: 'error', text: error instanceof Error ? error.message : 'Checkout could not be completed.' });
    } finally {
      setBusy(false);
    }
  }

  const flash = notice && (
    <div className={`notice notice-${notice.kind}`} role={notice.kind === 'error' ? 'alert' : 'status'}>
      <span>{notice.text}</span>
      <button className="icon-button notice-close" aria-label="Dismiss message" onClick={() => setNotice(null)}><X size={16} /></button>
    </div>
  );

  return (
    <div className="app-shell">
      <div className="announcement"><Leaf size={14} /> Thoughtful finds, made for everyday living <span>✦</span> Free shipping on orders over $50</div>
      <header className="site-header">
        <button className="icon-button menu-button" aria-label="Open menu" onClick={() => setMobileMenu(!mobileMenu)}><Menu /></button>
        <button className="brand" onClick={() => { setView('shop'); setConfirmation(null); }} aria-label="Northstar Market home">
          <span className="brand-mark">✳</span><span>northstar<span className="brand-market">market</span></span>
        </button>
        <nav className={`main-nav${mobileMenu ? ' nav-open' : ''}`} aria-label="Main navigation">
          <button className={view === 'shop' ? 'nav-active' : ''} onClick={() => { setView('shop'); setConfirmation(null); setMobileMenu(false); }}>Shop all</button>
          <button onClick={() => { setCategory('Home'); setView('shop'); setMobileMenu(false); }}>Home & living</button>
          <button onClick={() => { setCategory('Wellness'); setView('shop'); setMobileMenu(false); }}>Feel-good finds</button>
        </nav>
        <div className="header-actions">
          <button className="icon-button account-button" aria-label={signedIn ? 'Account options' : 'Sign in'} onClick={() => signedIn ? void showOrders() : setAuthOpen(true)}>
            <CircleUserRound size={20} /><span className="account-label">{signedIn ? 'My account' : 'Sign in'}</span>
          </button>
          <button className="bag-button" onClick={() => { setCartOpen(true); if (signedIn) void loadCart(); else requireSignIn(); }} aria-label={`Open bag, ${itemCount} items`}>
            <ShoppingBag size={19} /><span className="bag-label">Bag</span><span className="bag-count">{itemCount}</span>
          </button>
        </div>
      </header>

      <main>
        {flash}
        {confirmation ? (
          <section className="confirmation page-wrap" aria-live="polite">
            <div className={`confirmation-icon ${confirmation.status === 'PAID' ? 'paid' : 'declined'}`}>
              {confirmation.status === 'PAID' ? <PackageCheck size={34} /> : <X size={32} />}
            </div>
            <p className="eyebrow">{confirmation.status === 'PAID' ? 'A little something is on its way' : 'Simulation result'}</p>
            <h1>{confirmation.status === 'PAID' ? 'Order confirmed!' : 'Payment not approved'}</h1>
            <p className="confirmation-copy">
              {confirmation.status === 'PAID'
                ? 'Thanks for choosing thoughtful. Your order is in good hands.'
                : 'No payment was taken. Your bag is saved so you can try again.'}
            </p>
            <div className="order-receipt">
              <span>Order reference</span><strong>{confirmation.orderId}</strong>
              <span>Order total</span><strong>{money(confirmation.total)}</strong>
              <span>Payment</span><strong>{confirmation.status === 'PAID' ? 'Demo approved' : 'Demo declined'}</strong>
            </div>
            <p className="demo-caption">Demo checkout only — no real payment details were collected or charged.</p>
            <div className="confirmation-actions">
              {confirmation.status === 'DECLINED' && <button className="button button-primary" onClick={() => void checkout('DEMO_APPROVED')}>Try approved demo <ArrowRight size={17} /></button>}
              <button className="button button-secondary" onClick={() => { setConfirmation(null); setView('shop'); }}>Back to shopping</button>
              {confirmation.status === 'PAID' && <button className="text-button" onClick={() => void showOrders()}>View my orders</button>}
            </div>
          </section>
        ) : view === 'orders' ? (
          <section className="page-wrap orders-page">
            <button className="back-link" onClick={() => setView('shop')}><ArrowLeft size={16} /> Back to the market</button>
            <p className="eyebrow">Your Northstar story</p><h1>Past orders</h1>
            <p className="section-lede">All the good things you’ve found with us.</p>
            {ordersLoading ? <div className="loading-state"><LoaderCircle className="spin" /> Gathering your orders…</div>
              : ordersError ? <div className="empty-state"><p>{ordersError}</p><button className="button button-secondary" onClick={() => void showOrders()}>Try again</button></div>
                : orders.length === 0 ? <div className="empty-state"><span className="empty-emoji">📦</span><h2>Your story starts here</h2><p>When you place an order, you’ll find it here.</p><button className="button button-primary" onClick={() => setView('shop')}>Explore the market <ArrowRight size={16} /></button></div>
                  : <div className="orders-list">{orders.map((order) => <article className="order-card" key={order.orderId}>
                    <div className="order-card-head"><div><span className="eyebrow">Order</span><h2>{order.orderId}</h2></div><span className={`status-pill ${order.status.toLowerCase()}`}>{order.status}</span></div>
                    <div className="order-card-foot"><span>{order.createdAt ? new Date(order.createdAt).toLocaleDateString() : 'Thank you for shopping with us'}</span><strong>{money(order.total)}</strong></div>
                    {order.items?.length ? <p className="order-items">{order.items.map((item) => `${item.quantity} × ${item.name}`).join(' · ')}</p> : null}
                  </article>)}</div>}
          </section>
        ) : (
          <>
            <section className="hero">
              <div className="hero-inner">
                <div className="hero-copy">
                  <p className="eyebrow"><span className="eyebrow-star">✳</span> GOOD THINGS, FOUND</p>
                  <h1>A little more<br /><em>everyday wonder.</em></h1>
                  <p>Considered objects for slower mornings, softer landings, and all the little moments in between.</p>
                  <button className="button button-primary hero-cta" onClick={() => document.getElementById('shop')?.scrollIntoView({ behavior: 'smooth' })}>Find your something <ArrowDown size={17} /></button>
                  <div className="hero-note"><span className="note-avatars">☺ ☺ ☺</span><span>Loved by 12,000+ thoughtful shoppers</span></div>
                </div>
                <div className="hero-art" aria-label="Illustration of a sunny, cozy living room">
                  <div className="sun-disc" /><div className="hero-window"><span /><span /></div>
                  <div className="hero-plant">🌿</div><div className="hero-vase">🏺</div>
                  <div className="hero-chair"><div className="chair-back" /><div className="chair-seat" /><div className="chair-leg left" /><div className="chair-leg right" /></div>
                  <div className="hero-rug" /><div className="hero-art-label">A slower kind of Sunday <span>↗</span></div>
                </div>
              </div>
            </section>

            <section className="shop-section page-wrap" id="shop">
              <div className="section-heading">
                <div><p className="eyebrow">THE GOOD STUFF</p><h2>Find your new favorite.</h2><p className="section-lede">Useful, beautiful, and just a little bit unexpected.</p></div>
                <div className="shop-trust"><Heart size={16} /> Small-batch picks, big-time loved</div>
              </div>
              <div className="shop-toolbar">
                <div className="category-list" aria-label="Filter by category">
                  {categories.map((item) => <button key={item} className={`category-chip${category === item ? ' selected' : ''}`} onClick={() => setCategory(item)}>{item}</button>)}
                </div>
                <label className="search-box"><Search size={17} /><span className="sr-only">Search products</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Find something…" /></label>
              </div>
              {productsLoading ? <div className="loading-state"><LoaderCircle className="spin" /> Finding the good stuff…</div>
                : productsError ? <div className="empty-state"><span className="empty-emoji">☁️</span><h2>We’re having a little moment</h2><p>{productsError}</p><button className="button button-secondary" onClick={() => void loadProducts()}>Try again <ArrowRight size={16} /></button></div>
                  : filteredProducts.length === 0 ? <div className="empty-state compact-empty"><span className="empty-emoji">🔎</span><h2>No finds just yet</h2><p>Try a different search or category.</p><button className="text-button" onClick={() => { setSearch(''); setCategory('All finds'); }}>Clear filters</button></div>
                    : <div className="product-grid">{filteredProducts.map((product, index) => <article className="product-card" key={product.id}>
                      <div className="product-image-wrap"><ProductArt product={product} /><span className={`product-tag tag-${index % 3}`}>{index % 3 === 0 ? 'A little favorite' : index % 3 === 1 ? 'Good for gifting' : 'Thoughtfully made'}</span></div>
                      <div className="product-info"><div className="product-category">{product.category}</div><div className="product-title-row"><h3>{product.name}</h3><span className="product-price">{money(product.price)}</span></div><p>{product.description || 'A thoughtfully chosen everyday essential.'}</p>
                        <button className="add-button" onClick={() => void addItem(product)} disabled={busy || product.stock <= 0}>{product.stock <= 0 ? 'All gone for now' : <><Plus size={16} /> Add to bag</>}</button>
                      </div>
                    </article>)}</div>}
            </section>
            <section className="promise-strip page-wrap">
              <div><span className="promise-icon">✳</span><div><strong>Picked with purpose</strong><span>Good design, thoughtful details.</span></div></div>
              <div><span className="promise-icon">♡</span><div><strong>Small makers, big heart</strong><span>We love knowing who made it.</span></div></div>
              <div><span className="promise-icon">↺</span><div><strong>Easy does it</strong><span>30 days to find your fit.</span></div></div>
            </section>
          </>
        )}
      </main>

      <footer className="site-footer"><button className="brand footer-brand" onClick={() => { setView('shop'); setConfirmation(null); }}><span className="brand-mark">✳</span><span>northstar<span className="brand-market">market</span></span></button><span>Good things, found. © {new Date().getFullYear()} Northstar Market</span><button className="footer-orders" onClick={() => void showOrders()}>Your orders <ArrowRight size={14} /></button></footer>

      {cartOpen && <div className="overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) setCartOpen(false); }}>
        <aside className="cart-drawer" role="dialog" aria-modal="true" aria-labelledby="cart-title">
          <div className="drawer-head"><div><p className="eyebrow">YOUR GOOD FINDS</p><h2 id="cart-title">Your bag <span>({itemCount})</span></h2></div><button className="icon-button" aria-label="Close bag" onClick={() => setCartOpen(false)}><X /></button></div>
          {!signedIn ? <div className="empty-state drawer-empty"><span className="empty-emoji">🛍️</span><h2>Let’s keep your finds</h2><p>Sign in to see your bag and pick up where you left off.</p><button className="button button-primary" onClick={() => { setCartOpen(false); setAuthOpen(true); }}>Sign in to continue</button></div>
            : cartLoading ? <div className="loading-state"><LoaderCircle className="spin" /> Loading your bag…</div>
              : cart.items.length === 0 ? <div className="empty-state drawer-empty"><span className="empty-emoji">🪴</span><h2>A little room for something good</h2><p>Your bag is empty. There’s always something lovely to find.</p><button className="button button-primary" onClick={() => setCartOpen(false)}>Explore the market</button></div>
                : <><div className="cart-items">{cart.items.map((item) => <article className="cart-item" key={item.productId}>
                  <div className="cart-item-art">{productArt[products.find((p) => p.id === item.productId)?.category ?? 'Everyday'] ?? '✨'}</div>
                  <div className="cart-item-info"><h3>{item.name}</h3><span>{money(item.price)} each</span><div className="quantity-control"><span>Qty {item.quantity}</span><button className="remove-button" onClick={() => void removeItem(item.productId)} disabled={busy}>Remove</button></div></div><strong>{money(item.price * item.quantity)}</strong>
                </article>)}</div>
                <div className="drawer-bottom"><div className="subtotal"><span>Subtotal</span><strong>{money(cart.total)}</strong></div><p>Shipping and any applicable taxes are calculated at checkout.</p>
                  <div className="demo-box"><LockKeyhole size={15} /><span><strong>Demo checkout</strong> — no real card details, ever.</span></div>
                  <div className="payment-actions"><button className="button button-primary" disabled={busy || cart.items.length === 0} onClick={() => void checkout('DEMO_APPROVED')}>{busy ? <LoaderCircle className="spin" size={17} /> : <Check size={17} />} Simulate approved payment</button>
                    <button className="button button-decline" disabled={busy || cart.items.length === 0} onClick={() => void checkout('DEMO_DECLINED')}>Simulate declined payment</button></div>
                </div></>}
        </aside>
      </div>}

      {authOpen && <div className="overlay auth-overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) setAuthOpen(false); }}>
        <section className="auth-dialog" role="dialog" aria-modal="true" aria-labelledby="auth-title">
          <button className="icon-button auth-close" aria-label="Close sign in" onClick={() => setAuthOpen(false)}><X /></button>
          <div className="auth-icon">✳</div><p className="eyebrow">A GOOD PLACE TO BEGIN</p>
          <h2 id="auth-title">{authMode === 'login' ? 'Welcome back.' : 'Make yourself at home.'}</h2>
          <p className="auth-copy">{authMode === 'login' ? 'Sign in to see your bag and past orders.' : 'Create an account to save the things you love.'}</p>
          <form onSubmit={(event) => void authenticate(event)}>
            <label>Email address<input name="email" type="email" autoComplete="email" required value={email} onChange={(event) => setEmail(event.target.value)} placeholder="you@example.com" /></label>
            <label>Password<input name="password" type="password" autoComplete={authMode === 'login' ? 'current-password' : 'new-password'} minLength={6} required placeholder="At least 6 characters" /></label>
            <button className="button button-primary auth-submit" disabled={busy}>{busy && <LoaderCircle className="spin" size={17} />}{authMode === 'login' ? 'Sign in' : 'Create account'} <ArrowRight size={17} /></button>
          </form>
          <p className="auth-switch">{authMode === 'login' ? 'New around here?' : 'Already have an account?'} <button onClick={() => { setAuthMode(authMode === 'login' ? 'register' : 'login'); setNotice(null); }}>{authMode === 'login' ? 'Create an account' : 'Sign in'}</button></p>
          <div className="auth-secure"><LockKeyhole size={13} /> Your account details stay private.</div>
        </section>
      </div>}
      {signedIn && <button className="signout-fab" onClick={() => void signOut()} title="Sign out"><ChevronDown size={14} /> {email}</button>}
    </div>
  );
}

export default App;
