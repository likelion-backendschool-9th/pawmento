CREATE TABLE IF NOT EXISTS post_view_counts (
  post_id BIGINT PRIMARY KEY REFERENCES posts(id) ON DELETE CASCADE,
  view_count BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS post_view_times (
  post_id BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
  member_id BIGINT NOT NULL REFERENCES member(id) ON DELETE CASCADE,
  last_counted_at TIMESTAMP WITH TIME ZONE NOT NULL,
  PRIMARY KEY (post_id, member_id)
);

CREATE INDEX IF NOT EXISTS ix_post_view_times_member_id ON post_view_times (member_id);
CREATE INDEX IF NOT EXISTS ix_post_view_times_last_counted_at ON post_view_times (last_counted_at);
