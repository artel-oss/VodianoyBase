-- Commit:  8e674c1984d3742be0e95929a3f85272c79e8491646cfe6425d24a66f49c44db
-- Parent:  1841994b2da204cfd85167e18d5a4c5b8218f5287a8226b2fcb6e2c72cb2c643
-- Author:  alice
-- Date:    2026-12-25T04:35:00.350312Z
-- Message: Index ledger by account (zero-downtime)

-- UP SQL. Without -- pgvc:step everything runs in one transaction together with the commit.
-- If any statement fails, nothing is applied.

-- pgvc:step
CREATE INDEX CONCURRENTLY ledger_account_idx ON billing.ledger (account);
-- pgvc:step
