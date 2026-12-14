CREATE TABLE IF NOT EXISTS game_exit_receipts (
  session_id  CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  request_id  CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  reply_json  JSON NOT NULL,
  PRIMARY KEY (session_id, request_id),
  CONSTRAINT fk_exit_receipt_session FOREIGN KEY (session_id) REFERENCES user_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB;
