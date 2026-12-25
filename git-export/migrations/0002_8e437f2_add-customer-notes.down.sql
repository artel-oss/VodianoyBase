-- Commit:  8e437f288410414fe2b37eb2f0a900a0c61b44ddf40a1dbacbd6267d3324489b
-- Parent:  7d527319c2d0ba2fabc13c5e9f91f408ff0ef75984e1145797f1014479fef740
-- Author:  bob
-- Date:    2026-12-25T04:33:31.088533Z
-- Message: Add customer notes

-- WARNING: Running this script drops table sales.notes together with all its data (8192 bytes).

ALTER TABLE sales.notes DROP CONSTRAINT notes_customer_id_fkey;
DROP TABLE sales.notes;
