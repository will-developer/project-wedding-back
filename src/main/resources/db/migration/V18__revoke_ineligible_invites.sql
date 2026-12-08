ALTER TABLE invite_group ADD COLUMN credential_version bigint NOT NULL DEFAULT 0;

CREATE TABLE revoked_invite_code (
    code varchar(6) PRIMARY KEY
);

WITH revoked AS (
    SELECT ig.id, ig.invite_code FROM invite_group ig
    WHERE ig.invite_code IS NOT NULL
      AND EXISTS (SELECT 1 FROM guest g WHERE g.group_id = ig.id AND g.is_supplier)
      AND NOT EXISTS (SELECT 1 FROM guest g WHERE g.group_id = ig.id AND NOT g.is_supplier)
), invalidated AS (
    UPDATE invite_group ig SET invite_code = NULL, credential_version = credential_version + 1
    FROM revoked WHERE ig.id = revoked.id
    RETURNING revoked.invite_code
)
INSERT INTO revoked_invite_code (code) SELECT invite_code FROM invalidated;
