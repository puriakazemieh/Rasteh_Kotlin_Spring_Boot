ALTER TABLE conversations ADD COLUMN last_product_id bigint;
ALTER TABLE messages ADD COLUMN has_photo boolean NOT NULL DEFAULT false;
ALTER TABLE messages ADD COLUMN client_request_id uuid;
CREATE UNIQUE INDEX uq_chat_message_request
    ON messages(conversation_id, sender_user_id, client_request_id);
CREATE TABLE chat_message_photos (
    message_id bigint PRIMARY KEY REFERENCES messages(id) ON DELETE CASCADE,
    jpeg_base64 text NOT NULL
);
