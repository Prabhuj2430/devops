import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import App from './App';
import type { Cart } from './types';

const mocks = vi.hoisted(() => ({
  products: vi.fn(),
  cart: vi.fn(),
  checkout: vi.fn(),
  orders: vi.fn(),
  authenticate: vi.fn(),
  addToCart: vi.fn(),
  removeFromCart: vi.fn(),
}));

vi.mock('./api', () => ({
  api: mocks,
  authStorage: {
    getToken: () => window.localStorage.getItem('northstar_token'),
    getEmail: () => window.localStorage.getItem('northstar_email'),
    set: (token: string, email: string) => {
      window.localStorage.setItem('northstar_token', token);
      window.localStorage.setItem('northstar_email', email);
    },
    clear: () => {
      window.localStorage.removeItem('northstar_token');
      window.localStorage.removeItem('northstar_email');
    },
  },
  ApiError: class ApiError extends Error {},
}));

const products = [
  { id: 'mug', name: 'Sunday Ceramic Mug', description: 'A slow morning essential.', price: 28, image: '☕', category: 'Kitchen', stock: 8 },
  { id: 'soap', name: 'Garden Hand Soap', description: 'A fresh little ritual.', price: 16, image: '🧼', category: 'Wellness', stock: 5 },
];

const sampleCart: Cart = {
  items: [{ productId: 'mug', name: 'Sunday Ceramic Mug', price: 28, quantity: 1 }],
  total: 28,
};

afterEach(cleanup);

function renderStore() {
  return render(<App />);
}

describe('Northstar Market storefront', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    mocks.products.mockResolvedValue(products);
    mocks.cart.mockResolvedValue(sampleCart);
    mocks.checkout.mockResolvedValue({ orderId: 'NS-1042', status: 'PAID', total: 28 });
    mocks.orders.mockResolvedValue([]);
    mocks.authenticate.mockResolvedValue({ token: 'test-token', email: 'shopper@example.com' });
  });

  it('renders products and filters by search and category', async () => {
    renderStore();
    expect(await screen.findByRole('heading', { name: 'Sunday Ceramic Mug' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Garden Hand Soap' })).toBeInTheDocument();

    fireEvent.change(screen.getByRole('textbox', { name: 'Search products' }), { target: { value: 'garden' } });
    expect(screen.getByRole('heading', { name: 'Garden Hand Soap' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Sunday Ceramic Mug' })).not.toBeInTheDocument();

    fireEvent.change(screen.getByRole('textbox', { name: 'Search products' }), { target: { value: '' } });
    fireEvent.click(screen.getByRole('button', { name: 'Wellness' }));
    expect(screen.getByRole('heading', { name: 'Garden Hand Soap' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Sunday Ceramic Mug' })).not.toBeInTheDocument();
  });

  it('shows the signed-in cart and supports removing a product', async () => {
    window.localStorage.setItem('northstar_token', 'test-token');
    renderStore();
    fireEvent.click(screen.getByRole('button', { name: /open bag/i }));
    const drawer = await screen.findByRole('dialog', { name: /your bag/i });
    expect(within(drawer).getByText('Sunday Ceramic Mug')).toBeInTheDocument();
    expect(within(drawer).getAllByText('$28.00')).toHaveLength(2);
    fireEvent.click(within(drawer).getByRole('button', { name: 'Remove' }));
    await waitFor(() => expect(mocks.removeFromCart).toHaveBeenCalledWith('mug'));
    expect(mocks.cart).toHaveBeenCalled();
  });

  it('clearly identifies the checkout as a demo simulation', async () => {
    window.localStorage.setItem('northstar_token', 'test-token');
    renderStore();
    fireEvent.click(screen.getByRole('button', { name: /open bag/i }));
    const drawer = await screen.findByRole('dialog', { name: /your bag/i });
    expect(within(drawer).getByText(/no real card details, ever/i)).toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: /simulate approved payment/i })).toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: /simulate declined payment/i })).toBeInTheDocument();
    expect(within(drawer).queryByLabelText(/card number|cvv|credit card/i)).not.toBeInTheDocument();
  });

  it('confirms an approved demo payment and displays the reference', async () => {
    window.localStorage.setItem('northstar_token', 'test-token');
    renderStore();
    fireEvent.click(screen.getByRole('button', { name: /open bag/i }));
    const drawer = await screen.findByRole('dialog', { name: /your bag/i });
    fireEvent.click(within(drawer).getByRole('button', { name: /simulate approved payment/i }));
    expect(await screen.findByRole('heading', { name: 'Order confirmed!' })).toBeInTheDocument();
    expect(screen.getByText('NS-1042')).toBeInTheDocument();
    expect(screen.getByText(/no real payment details were collected or charged/i)).toBeInTheDocument();
    expect(mocks.checkout).toHaveBeenCalledWith('DEMO_APPROVED');
  });

  it('explains a declined demo payment and keeps the bag recoverable', async () => {
    window.localStorage.setItem('northstar_token', 'test-token');
    mocks.checkout.mockResolvedValue({ orderId: 'NS-1043', status: 'DECLINED', total: 28 });
    renderStore();
    fireEvent.click(screen.getByRole('button', { name: /open bag/i }));
    const drawer = await screen.findByRole('dialog', { name: /your bag/i });
    fireEvent.click(within(drawer).getByRole('button', { name: /simulate declined payment/i }));
    expect(await screen.findByRole('heading', { name: 'Payment not approved' })).toBeInTheDocument();
    expect(screen.getByText(/no payment was taken/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /try approved demo/i })).toBeInTheDocument();
    expect(mocks.checkout).toHaveBeenCalledWith('DEMO_DECLINED');
  });
});
