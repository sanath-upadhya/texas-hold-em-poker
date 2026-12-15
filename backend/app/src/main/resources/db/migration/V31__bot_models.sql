-- Which trained model each server has loaded (Admin › Bots shows it). Each server writes its own
-- row when it loads or fails to load a model and every minute with how often its bots fell back
-- from the model to their rules in the last 24 hours.
CREATE TABLE bot_model_nodes (
    node_id       VARCHAR(100) PRIMARY KEY,
    -- The release, e.g. bot-model-v12; NULL while none is loaded.
    model_tag     VARCHAR(100),
    loaded_at     TIMESTAMPTZ,
    -- ModelInfo: published, self-play hands, acceptance results.
    info          JSONB,
    -- The last thing that went wrong finding, downloading or loading a model, and when.
    error         TEXT,
    error_at      TIMESTAMPTZ,
    fallbacks_24h BIGINT       NOT NULL DEFAULT 0,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
