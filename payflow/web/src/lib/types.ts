// Shapes from BUILD-CONTRACT.md §5–§9 (snake_case, money in paise).

export type Role = "MERCHANT" | "ADMIN";
export type MerchantStatus = "REGISTERED" | "PENDING_VERIFICATION" | "ACTIVE" | "SUSPENDED";

export interface User {
  id: string;
  email: string;
  name: string;
  role: Role;
  merchant_id: string | null;
}

export interface Merchant {
  merchant_id: string;
  business_name: string;
  business_type: string;
  owner_name: string;
  email: string;
  mobile: string;
  website: string;
  country: string;
  default_currency: string;
  status: MerchantStatus;
  allowed_redirect_origins: string[];
  created_at: string;
  updated_at?: string;
  user_email?: string;
}

export interface Me {
  user: User;
  merchant: Merchant | null;
}

export interface Paged<T> {
  data: T[];
  page: number;
  size: number;
  total: number;
}

export interface DataList<T> {
  data: T[];
}

export type PaymentStatus =
  | "CREATED"
  | "REQUIRES_PAYMENT_METHOD"
  | "PROCESSING"
  | "PENDING"
  | "SUCCEEDED"
  | "FAILED"
  | "CANCELLED";

export type PaymentMethod = "UPI" | "CARD" | "NETBANKING";
export type FraudDecision = "ALLOW" | "REVIEW" | "BLOCK";
export type RiskLevel = "LOW" | "MEDIUM" | "HIGH" | "UNKNOWN";
export type FraudStatus = "NONE" | "HELD" | "APPROVED" | "REJECTED";

export interface Payment {
  payment_id: string;
  object: "payment";
  merchant_id: string;
  order_id: string;
  customer_id: string;
  amount: number;
  currency: string;
  description: string | null;
  status: PaymentStatus;
  payment_method: PaymentMethod | null;
  failure_code: string | null;
  failure_message: string | null;
  cancellation_reason: string | null;
  fraud: {
    decision: FraudDecision | null;
    risk_score: number | null;
    risk_level: RiskLevel | null;
    fraud_status: FraudStatus | null;
  } | null;
  created_at: string;
  updated_at: string;
  succeeded_at: string | null;
  expires_at: string | null;
}

export interface StatusHistoryItem {
  from_status: PaymentStatus | null;
  to_status: PaymentStatus;
  reason: string | null;
  actor: string;
  created_at: string;
}

export interface Transaction {
  txn_id: string;
  payment_id: string;
  merchant_id: string;
  order_id: string;
  customer_id: string;
  amount: number;
  currency: string;
  payment_method: PaymentMethod;
  method_detail: string | null;
  status: "SUCCEEDED" | "FAILED" | "PENDING" | "CANCELLED";
  failure_code: string | null;
  risk_level: RiskLevel | null;
  created_at: string;
  completed_at?: string | null;
  simulated_outcome?: string | null;
}

export interface CheckoutSession {
  payment_id: string;
  merchant_name: string;
  order_id: string;
  description: string | null;
  amount: number;
  currency: string;
  status: PaymentStatus;
  expires_at: string;
  return_url: string;
  cancel_url: string;
  test_mode: boolean;
  failure_message: string | null;
}

export interface ConfirmResult {
  payment_id: string;
  status: PaymentStatus;
  failure_code: string | null;
  failure_message: string | null;
  redirect_url: string | null;
}

export interface Balance {
  merchant_id: string;
  currency: string;
  available: number;
  held: number;
  paid_out: number;
  total_received: number;
}

export interface Posting {
  account_type: string;
  direction: "DEBIT" | "CREDIT";
  amount: number;
}

export interface LedgerEntry {
  entry_id: string;
  entry_type: "PAYMENT_CREDIT" | "HOLD_RELEASE" | "HOLD_REVERSAL" | "PAYOUT";
  source_id: string;
  merchant_id?: string;
  amount: number;
  currency: string;
  description: string | null;
  created_at: string;
  postings: Posting[];
}

export interface Payout {
  payout_id: string;
  merchant_id: string;
  amount: number;
  currency: string;
  status: string;
  created_at: string;
}

export interface ApiKey {
  key_id: string;
  type: "PUBLISHABLE" | "SECRET";
  mode: string;
  display: string;
  status: "ACTIVE" | "REVOKED";
  created_at: string;
  last_used_at: string | null;
  revoked_at: string | null;
}

export interface CreatedSecretKey {
  key_id: string;
  type: "SECRET";
  secret: string;
  display: string;
  created_at: string;
  warning?: string;
}

export interface WebhookEndpoint {
  id: string;
  url: string;
  status: "ACTIVE" | "DISABLED";
  created_at: string;
}

export interface CreatedWebhookEndpoint extends WebhookEndpoint {
  signing_secret: string;
}

export interface AnalyticsSummary {
  total_volume: number;
  successful_payments: number;
  failed_payments: number;
  pending_payments: number;
  cancelled_payments: number;
  total_payments: number;
  success_rate: number;
  average_transaction_value: number;
  flagged_transactions: number;
  blocked_transactions: number;
  available_balance: number | null;
  held_balance: number | null;
  currency: string;
}

export type Granularity = "day" | "week" | "month";

export interface RevenueSeries {
  granularity: Granularity;
  data: { period: string; volume: number; count: number }[];
}

export interface StatusBreakdown {
  data: { status: PaymentStatus; count: number; volume: number }[];
}

export interface AnalyticsFraudStats {
  by_risk_level: { risk_level: RiskLevel; count: number }[];
  by_decision: { decision: FraudDecision; count: number }[];
  flagged_volume: number;
}

export interface PaymentFact {
  payment_id: string;
  merchant_id: string;
  order_id: string;
  customer_id: string;
  amount: number;
  currency: string;
  status: PaymentStatus;
  payment_method: PaymentMethod | null;
  fraud_decision: FraudDecision | null;
  risk_level: RiskLevel | null;
  risk_score: number | null;
  flagged: boolean;
  failure_code: string | null;
  created_at: string;
  updated_at: string;
}

export interface MerchantAnalyticsRow {
  merchant_id: string;
  total_volume: number;
  payments: number;
  success_rate: number;
  flagged: number;
}

export interface MerchantStats {
  total: number;
  active: number;
  pending_verification: number;
  suspended: number;
}

export interface LedgerSummary {
  currency: string;
  total_received: number;
  total_available: number;
  total_held: number;
  total_paid_out: number;
  total_reversed: number;
  entries: number;
  trial_balance_ok: boolean;
}

export type ReviewStatus = "NONE" | "PENDING" | "APPROVED" | "REJECTED";

export interface FraudAssessment {
  assessment_id: string;
  payment_id: string;
  merchant_id: string;
  amount: number;
  currency: string;
  payment_method: PaymentMethod | null;
  rules_score: number | null;
  ai_score: number | null;
  final_score: number;
  risk_level: RiskLevel;
  decision: FraudDecision;
  reason_codes: string[];
  explanation: string | null;
  provider: string | null;
  model: string | null;
  prompt_version?: string | null;
  ai_status: "OK" | "TIMEOUT" | "ERROR" | "SKIPPED" | null;
  ai_latency_ms: number | null;
  review_status: ReviewStatus;
  reviewed_by: string | null;
  review_note: string | null;
  reviewed_at: string | null;
  created_at: string;
  features?: Record<string, unknown> | null;
}

export interface AdminFraudStats {
  total: number;
  by_decision: Partial<Record<FraudDecision, number>>;
  by_risk_level: Partial<Record<RiskLevel, number>>;
  by_provider: Record<string, number>;
  ai_failures: number;
  avg_ai_latency_ms: number | null;
  pending_reviews: number;
  top_reason_codes: { code: string; count: number }[];
  provider_configured: string;
}

export interface AuditLog {
  id: string | number;
  actor_role: string | null;
  actor_user_id: string | null;
  merchant_id: string | null;
  action: string;
  details: unknown;
  created_at: string;
}

export interface RegisterResult {
  merchant_id: string;
  status: MerchantStatus;
  dev_verification_url?: string | null;
}

export interface LoginResult {
  access_token: string;
  token_type: string;
  expires_in: number;
  user: User;
}
