-- PayFlow ledger: double-entry bookkeeping. NO fees: the merchant receives the full amount.
-- Balance convention: account_balances.balance = sum(credits) - sum(debits) for every account,
-- so across all accounts the balances always sum to zero (trial balance).

CREATE TABLE accounts (
    account_id   uuid        PRIMARY KEY,
    merchant_id  varchar(32),                       -- NULL for platform accounts
    type         varchar(40) NOT NULL CHECK (type IN ('CUSTOMER_FUNDS_CLEARING','MERCHANT_AVAILABLE','MERCHANT_HELD','PAYOUT_CLEARING','REFUND_CLEARING')),
    currency     varchar(3)  NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_accounts_owner_type_currency UNIQUE NULLS NOT DISTINCT (merchant_id, type, currency)
);

CREATE TABLE account_balances (
    account_id uuid    PRIMARY KEY REFERENCES accounts(account_id),
    balance    bigint  NOT NULL DEFAULT 0,
    version    integer NOT NULL DEFAULT 0
);

CREATE TABLE journal_entries (
    entry_id     varchar(20)  PRIMARY KEY,
    source_type  varchar(20)  NOT NULL CHECK (source_type IN ('PAYMENT','PAYOUT')),
    source_id    varchar(64)  NOT NULL,
    entry_type   varchar(20)  NOT NULL CHECK (entry_type IN ('PAYMENT_CREDIT','HOLD_RELEASE','HOLD_REVERSAL','PAYOUT')),
    merchant_id  varchar(32)  NOT NULL,
    amount       bigint       NOT NULL CHECK (amount > 0),
    currency     varchar(3)   NOT NULL,
    description  varchar(255),
    event_id     varchar(64),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_journal_source UNIQUE (source_type, source_id, entry_type)
);
CREATE INDEX ix_journal_merchant_created ON journal_entries (merchant_id, created_at DESC);

CREATE TABLE postings (
    id          bigserial   PRIMARY KEY,
    entry_id    varchar(20) NOT NULL REFERENCES journal_entries(entry_id),
    account_id  uuid        NOT NULL REFERENCES accounts(account_id),
    direction   varchar(6)  NOT NULL CHECK (direction IN ('DEBIT','CREDIT')),
    amount      bigint      NOT NULL CHECK (amount > 0)
);
CREATE INDEX ix_postings_entry ON postings (entry_id);
CREATE INDEX ix_postings_account ON postings (account_id);

CREATE TABLE payouts (
    payout_id    varchar(20) PRIMARY KEY,
    merchant_id  varchar(32) NOT NULL,
    amount       bigint      NOT NULL CHECK (amount > 0),
    currency     varchar(3)  NOT NULL,
    status       varchar(10) NOT NULL CHECK (status IN ('PAID')),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_payouts_merchant_created ON payouts (merchant_id, created_at DESC);
