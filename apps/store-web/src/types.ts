export interface Product {
  id: string;
  name: string;
  description: string;
  price: number;
  image: string;
  category: string;
  stock: number;
}

export interface CartItem {
  productId: string;
  name: string;
  price: number;
  quantity: number;
}

export interface Cart {
  items: CartItem[];
  total: number;
}

export interface Order {
  orderId: string;
  status: string;
  total: number;
  createdAt?: string;
  items?: CartItem[];
}

export interface AuthResult {
  token: string;
  email: string;
}
