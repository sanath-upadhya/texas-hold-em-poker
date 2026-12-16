-- Table chat moves to chat-starter, whose own V1 (db/modules/chat) makes chat_messages and
-- chat_mutes. The rows are kept: table_chat_messages becomes chat_messages with the table id as
-- its room, and neither table keeps foreign keys (the starter sees accounts through UserDirectory,
-- and rooms are whatever the host names them). application.yml baselines module "chat" at 1, so
-- the starter's V1 is skipped here.

DO $$
DECLARE
    fk record;
BEGIN
    FOR fk IN
        SELECT conrelid::regclass AS tbl, conname FROM pg_constraint
        WHERE contype = 'f' AND conrelid IN ('table_chat_messages'::regclass, 'chat_mutes'::regclass)
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', fk.tbl, fk.conname);
    END LOOP;
END $$;

ALTER TABLE table_chat_messages RENAME TO chat_messages;
ALTER TABLE chat_messages RENAME COLUMN table_id TO room;
ALTER TABLE chat_messages ALTER COLUMN room TYPE VARCHAR(64) USING room::text;
ALTER TABLE chat_messages RENAME CONSTRAINT table_chat_messages_pkey TO chat_messages_pkey;
ALTER SEQUENCE table_chat_messages_id_seq RENAME TO chat_messages_id_seq;
ALTER INDEX ix_table_chat_messages_table RENAME TO ix_chat_messages_room;
ALTER INDEX ix_table_chat_messages_created RENAME TO ix_chat_messages_created;
