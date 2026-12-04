-- CV layouts she saved under a name, to pick next to the built-in ones. A draft that uses one
-- holds its own copy of the spec, so renaming, editing or deleting a saved layout never changes
-- or breaks a CV already laid out with it. The spec is validated on save and again whenever it
-- is read, because the vocabulary can tighten after a row was written.
CREATE TABLE saved_cv_layouts (
    id         uuid DEFAULT uuid_generate_v4() NOT NULL,
    user_id    uuid NOT NULL,
    name       text NOT NULL,
    spec       jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT saved_cv_layouts_pkey PRIMARY KEY (id),
    CONSTRAINT saved_cv_layouts_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT saved_cv_layouts_name_check CHECK (char_length(btrim(name)) BETWEEN 1 AND 80)
);

CREATE INDEX idx_saved_cv_layouts_user ON saved_cv_layouts (user_id, updated_at DESC);
