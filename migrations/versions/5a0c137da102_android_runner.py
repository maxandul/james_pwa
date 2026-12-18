"""Add isolated, owner-authorized Android runner jobs and revocable devices."""
from alembic import op
import sqlalchemy as sa

revision = '5a0c137da102'
down_revision = 'd39b71c5fa26'
branch_labels = None
depends_on = None


def upgrade():
    op.create_table('runner_device',
        sa.Column('id', sa.Integer(), primary_key=True),
        sa.Column('household_id', sa.Integer(), sa.ForeignKey('household.id'), nullable=False),
        sa.Column('user_id', sa.Integer(), sa.ForeignKey('user.id'), nullable=False),
        sa.Column('auth_version', sa.Integer(), nullable=False),
        sa.Column('token_digest', sa.String(64), nullable=False, unique=True),
        sa.Column('created_at', sa.DateTime(), nullable=False),
        sa.Column('revoked_at', sa.DateTime()))
    op.create_index('ix_runner_device_household_id', 'runner_device', ['household_id'])
    op.create_table('runner_job',
        sa.Column('id', sa.String(36), primary_key=True),
        sa.Column('household_id', sa.Integer(), sa.ForeignKey('household.id'), nullable=False),
        sa.Column('device_id', sa.Integer(), sa.ForeignKey('runner_device.id'), nullable=False),
        sa.Column('plan_id', sa.Integer(), sa.ForeignKey('purchase_plan.id'), nullable=False, unique=True),
        sa.Column('targets', sa.JSON(), nullable=False),
        sa.Column('state', sa.String(16), nullable=False),
        sa.Column('result', sa.JSON()),
        sa.Column('created_at', sa.DateTime(), nullable=False),
        sa.Column('expires_at', sa.DateTime(), nullable=False),
        sa.Column('claimed_at', sa.DateTime()),
        sa.Column('finished_at', sa.DateTime()),
        sa.Column('reviewed_at', sa.DateTime()),
        sa.Column('version', sa.Integer(), nullable=False),
        sa.CheckConstraint("state IN ('queued','running','verified','stopped','cancelled','reviewed')", name='runner_job_state'))
    op.create_index('ix_runner_job_household_id', 'runner_job', ['household_id'])
    op.create_index('runner_one_unresolved_job', 'runner_job', ['household_id'], unique=True,
        sqlite_where=sa.text("state IN ('queued','running','stopped')"),
        postgresql_where=sa.text("state IN ('queued','running','stopped')"))


def downgrade():
    op.drop_index('runner_one_unresolved_job', table_name='runner_job')
    op.drop_index('ix_runner_job_household_id', table_name='runner_job')
    op.drop_table('runner_job')
    op.drop_index('ix_runner_device_household_id', table_name='runner_device')
    op.drop_table('runner_device')
