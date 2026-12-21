// Shapes follow BUILD-CONTRACT §11 (camelCase JSON, money in paise).

export type Series = "Galaxy S" | "Galaxy Z";

export interface Customer {
  id?: string;
  customerRef?: string;
  name: string;
  email: string;
  mobile?: string | null;
  addressLine1?: string | null;
  addressLine2?: string | null;
  city?: string | null;
  state?: string | null;
  pincode?: string | null;
}

export interface Profile {
  name: string;
  email?: string;
  mobile: string;
  addressLine1: string;
  addressLine2: string;
  city: string;
  state: string;
  pincode: string;
}

export interface ColourSwatch {
  name: string;
  hex: string;
}

export interface ProductSummary {
  slug: string;
  name: string;
  series: Series | string;
  tagline: string;
  fromPrice: number;
  image: string;
  inStock: boolean;
  colours: ColourSwatch[];
}

export interface Variant {
  sku: string;
  colour: string;
  colourHex: string;
  storage: string;
  price: number;
  stock: number;
  image: string;
  active?: boolean;
}

export interface ProductDetail {
  slug: string;
  name: string;
  series: Series | string;
  tagline: string;
  description?: string;
  highlights?: string[];
  fromPrice?: number;
  image?: string;
  variants: Variant[];
}

export interface CartItem {
  sku: string;
  productName: string;
  slug: string;
  colour: string;
  storage: string;
  image: string;
  unitPrice: number;
  quantity: number;
  lineTotal: number;
  stock: number;
}

export interface Cart {
  items: CartItem[];
  itemCount: number;
  total: number;
  currency: string;
}

export type OrderStatus =
  | "PENDING_PAYMENT"
  | "PAID"
  | "PAYMENT_FAILED"
  | "CANCELLED"
  | "EXPIRED";

export interface OrderItem {
  sku: string;
  productName: string;
  colour: string;
  storage: string;
  unitPrice: number;
  quantity: number;
  lineTotal: number;
  image?: string;
  slug?: string;
}

export interface ShippingAddress {
  shippingName?: string;
  mobile?: string;
  addressLine1?: string;
  addressLine2?: string | null;
  city?: string;
  state?: string;
  pincode?: string;
}

export interface Order extends ShippingAddress {
  orderId: string;
  status: OrderStatus;
  total: number;
  currency: string;
  items?: OrderItem[];
  itemCount?: number;
  payflowPaymentId?: string | null;
  paymentStatus?: string | null;
  paymentAttempts?: number;
  createdAt?: string;
  paidAt?: string | null;
  updatedAt?: string;
  /** Some API builds may nest the address snapshot. */
  shipping?: ShippingAddress;
}

export interface CheckoutRequest {
  shippingName: string;
  mobile: string;
  addressLine1: string;
  addressLine2: string;
  city: string;
  state: string;
  pincode: string;
}

export interface CheckoutResponse {
  orderId: string;
  checkoutUrl: string;
}
