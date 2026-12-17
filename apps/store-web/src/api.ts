import type { AuthResult, Cart, CartItem, Order, Product } from './types';

const TOKEN_KEY = 'northstar_token';
const EMAIL_KEY = 'northstar_email';

export const authStorage = {
  getToken: () => localStorage.getItem(TOKEN_KEY),
  getEmail: () => localStorage.getItem(EMAIL_KEY),
  set: (token: string, email: string) => {
    localStorage.setItem(TOKEN_KEY, token);
    localStorage.setItem(EMAIL_KEY, email);
  },
  clear: () => {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(EMAIL_KEY);
  },
};

export class ApiError extends Error {
  status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const isProtected = path === '/api/cart' || path.startsWith('/api/cart/')
    || path === '/api/orders' || path.startsWith('/api/orders/')
    || path === '/api/checkout';
  const token = isProtected ? authStorage.getToken() : null;
  const headers = new Headers(options.headers);
  headers.set('Accept', 'application/json');
  if (options.body) headers.set('Content-Type', 'application/json');
  if (token) headers.set('Authorization', `Bearer ${token}`);

  let response: Response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch {
    throw new ApiError('We couldn’t reach the market. Check your connection and try again.', 0);
  }

  if (response.status === 401 && token) {
    authStorage.clear();
    window.dispatchEvent(new Event('northstar:unauthorized'));
  }
  if (!response.ok) {
    let message = response.status === 401
      ? 'Please sign in to continue.'
      : 'Something went wrong. Please try again.';
    try {
      const body = await response.json() as { message?: string; error?: string };
      message = body.message || body.error || message;
    } catch {
      // Keep the friendly fallback when a service returns no JSON error body.
    }
    throw new ApiError(message, response.status);
  }
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function numberValue(value: unknown, fallback = 0): number {
  const number = typeof value === 'number' ? value : Number(value);
  return Number.isFinite(number) ? number : fallback;
}

export function parseProducts(payload: unknown): Product[] {
  const source = Array.isArray(payload)
    ? payload
    : isRecord(payload) && (payload.id !== undefined || payload.productId !== undefined)
      ? [payload]
    : isRecord(payload) && Array.isArray(payload.products)
      ? payload.products
      : isRecord(payload) && Array.isArray(payload.items)
        ? payload.items
        : [];
  return source.flatMap((entry) => {
    if (!isRecord(entry)) return [];
    const id = entry.id ?? entry.productId;
    const name = entry.name ?? entry.title;
    if (id === undefined || name === undefined) return [];
    return [{
      id: String(id),
      name: String(name),
      description: String(entry.description ?? ''),
      price: numberValue(entry.price),
      image: String(entry.image ?? entry.emoji ?? ''),
      category: String(entry.category ?? 'Everyday'),
      stock: numberValue(entry.stock, 99),
    }];
  });
}

export function parseCart(payload: unknown): Cart {
  if (!isRecord(payload)) return { items: [], total: 0 };
  const rawItems = Array.isArray(payload.items) ? payload.items : [];
  const items = rawItems.flatMap((entry) => {
    if (!isRecord(entry)) return [];
    const productId = entry.productId ?? entry.id;
    if (productId === undefined) return [];
    return [{
      productId: String(productId),
      name: String(entry.name ?? 'Market find'),
      price: numberValue(entry.price),
      quantity: Math.max(0, numberValue(entry.quantity)),
    }];
  }).filter((item) => item.quantity > 0);
  const total = payload.total !== undefined
    ? numberValue(payload.total)
    : items.reduce((sum, item) => sum + item.price * item.quantity, 0);
  return { items, total };
}

export function parseOrders(payload: unknown): Order[] {
  const source = Array.isArray(payload)
    ? payload
    : isRecord(payload) && Array.isArray(payload.orders)
      ? payload.orders
      : isRecord(payload) && Array.isArray(payload.items)
        ? payload.items
        : [];
  return source.flatMap((entry) => {
    if (!isRecord(entry)) return [];
    const orderId = entry.orderId ?? entry.id;
    if (orderId === undefined) return [];
    const items = Array.isArray(entry.items)
      ? entry.items.flatMap((raw): CartItem[] => {
        if (!isRecord(raw)) return [];
        return [{
          productId: String(raw.productId ?? raw.id ?? ''),
          name: String(raw.name ?? 'Market find'),
          price: numberValue(raw.price),
          quantity: numberValue(raw.quantity),
        }];
      })
      : undefined;
    return [{
      orderId: String(orderId),
      status: String(entry.status ?? 'PLACED'),
      total: numberValue(entry.total),
      createdAt: typeof entry.createdAt === 'string' ? entry.createdAt : undefined,
      items,
    }];
  });
}

export const api = {
  products: async () => parseProducts(await request<unknown>('/api/products')),
  authenticate: (mode: 'login' | 'register', email: string, password: string) =>
    request<AuthResult>(`/api/auth/${mode}`, {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    }),
  cart: async () => parseCart(await request<unknown>('/api/cart')),
  addToCart: (productId: string, quantity = 1) =>
    request<unknown>('/api/cart/items', {
      method: 'POST',
      body: JSON.stringify({ productId, quantity }),
    }),
  removeFromCart: (productId: string) =>
    request<unknown>(`/api/cart/items/${encodeURIComponent(productId)}`, { method: 'DELETE' }),
  checkout: (paymentMethod: 'DEMO_APPROVED' | 'DEMO_DECLINED') =>
    request<Order>('/api/checkout', {
      method: 'POST',
      body: JSON.stringify({ paymentMethod }),
    }),
  orders: async () => parseOrders(await request<unknown>('/api/orders')),
};
