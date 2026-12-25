-- Commit:  1841994b2da204cfd85167e18d5a4c5b8218f5287a8226b2fcb6e2c72cb2c643
-- Parent:  8e437f288410414fe2b37eb2f0a900a0c61b44ddf40a1dbacbd6267d3324489b
-- Author:  bob
-- Date:    2026-12-25T04:33:31.151454Z
-- Message: Index notes by customer

CREATE INDEX notes_customer_idx ON sales.notes (customer_id);
