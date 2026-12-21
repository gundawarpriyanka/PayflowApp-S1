"""create analytics.processed_events and analytics.payment_facts

Revision ID: 0001
Revises:
Create Date: 2026-12-14
"""
import sqlalchemy as sa
from alembic import op

revision = "0001"
down_revision = None
branch_labels = None
depends_on = None

SCHEMA = "analytics"


def upgrade() -> None:
    op.create_table(
        "processed_events",
        sa.Column("event_id", sa.String(64), primary_key=True),
        sa.Column("processed_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        schema=SCHEMA,
    )
    op.create_table(
        "payment_facts",
        sa.Column("payment_id", sa.String(64), primary_key=True),
        sa.Column("merchant_id", sa.String(32), nullable=False),
        sa.Column("order_id", sa.String(255)),
        sa.Column("customer_id", sa.String(255)),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("status", sa.String(32), nullable=False),
        sa.Column("payment_method", sa.String(20)),
        sa.Column("fraud_decision", sa.String(10)),
        sa.Column("risk_level", sa.String(10)),
        sa.Column("risk_score", sa.Integer),
        sa.Column("flagged", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("failure_code", sa.String(64)),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.CheckConstraint("amount >= 0", name="ck_payment_facts_amount"),
        schema=SCHEMA,
    )
    op.create_index("ix_payment_facts_merchant_created", "payment_facts", ["merchant_id", "created_at"], schema=SCHEMA)
    op.create_index("ix_payment_facts_created", "payment_facts", ["created_at"], schema=SCHEMA)


def downgrade() -> None:
    op.drop_table("payment_facts", schema=SCHEMA)
    op.drop_table("processed_events", schema=SCHEMA)
