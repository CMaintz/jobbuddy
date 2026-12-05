-- One account per address whatever its case: providers report the same email in different
-- cases, and a case-sensitive key let each spelling become its own account. The index is on
-- lower(email) so the repository's lower(email) lookups use it. It is built without
-- CONCURRENTLY because Flyway runs each migration in a transaction.
CREATE UNIQUE INDEX users_email_lower_key ON users (lower(email));

ALTER TABLE users DROP CONSTRAINT users_email_key;
