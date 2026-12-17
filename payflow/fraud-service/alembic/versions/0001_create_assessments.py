"""create fraud.assessments

Revision ID: 0001
Revises:
Create Date: 2026-12-14
"""
import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects.postgresql import JSONB

revision = "0001"
down_revision = None
branch_labels = None
depends_on = None

SCHEMA = "fraud"


def upgrade() -> None:
    op.create_table(
        "assessments",
        sa.Column("assessment_id", sa.String(16), primary_key=True),
        sa.Column("payment_id", sa.String(64), nullable=False),
        sa.Column("merchant_id", sa.String(32), nullable=False),
        sa.Column("customer_ref_hash", sa.String(64)),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("payment_method", sa.String(20)),
        sa.Column("features", JSONB, nullable=False),
        sa.Column("rules_score", sa.Integer, nullable=False),
        sa.Column("ai_score", sa.Integer),
        sa.Column("final_score", sa.Integer, nullable=False),
        sa.Column("risk_level", sa.String(10), nullable=False),
        sa.Column("decision", sa.String(10), nullable=False),
        sa.Column("reason_codes", JSONB, nullable=False),
        sa.Column("explanation", sa.Text, nullable=False),
        sa.Column("provider", sa.String(20), nullable=False),
        sa.Column("model", sa.String(100)),
        sa.Column("prompt_version", sa.String(20)),
        sa.Column("ai_status", sa.String(10), nullable=False),
        sa.Column("ai_latency_ms", sa.Integer),
        sa.Column("review_status", sa.String(10), nullable=False, server_default="NONE"),
        sa.Column("reviewed_by", sa.String(64)),
        sa.Column("review_note", sa.Text),
        sa.Column("reviewed_at", sa.DateTime(timezone=True)),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("payment_id", name="uq_assessments_payment_id"),
        sa.CheckConstraint("amount > 0", name="ck_assessments_amount_positive"),
        sa.CheckConstraint("decision IN ('ALLOW','REVIEW','BLOCK')", name="ck_assessments_decision"),
        sa.CheckConstraint("risk_level IN ('LOW','MEDIUM','HIGH','UNKNOWN')", name="ck_assessments_risk_level"),
        sa.CheckConstraint("ai_status IN ('OK','TIMEOUT','ERROR','SKIPPED')", name="ck_assessments_ai_status"),
        sa.CheckConstraint("review_status IN ('NONE','PENDING','APPROVED','REJECTED')", name="ck_assessments_review_status"),
        schema=SCHEMA,
    )
    op.create_index("ix_assessments_merchant_id", "assessments", ["merchant_id"], schema=SCHEMA)
    op.create_index("ix_assessments_created_at", "assessments", ["created_at"], schema=SCHEMA)
    op.create_index("ix_assessments_decision_review", "assessments", ["decision", "review_status"], schema=SCHEMA)


def downgrade() -> None:
    op.drop_table("assessments", schema=SCHEMA)
