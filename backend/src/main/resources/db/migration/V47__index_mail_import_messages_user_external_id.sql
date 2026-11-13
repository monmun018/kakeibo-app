CREATE INDEX ix_mail_import_messages_user_external_id
    ON mail_import_messages (user_id, external_message_id);
