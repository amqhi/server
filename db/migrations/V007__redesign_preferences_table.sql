-- Recreate the preferences table since no production data exists yet.
-- A separate ID is unnecessary because each preference is uniquely identified by the user ID and app type.
DROP TABLE IF EXISTS "preferences";

CREATE TABLE "preferences" (
       "user_id" UUID NOT NULL,
       "app_type" APP_TYPE NOT NULL,
       "data" JSONB NOT NULL,
       PRIMARY KEY ("user_id", "app_type")
);