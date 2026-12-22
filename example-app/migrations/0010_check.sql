ALTER TABLE "articles" ADD COLUMN "updated_at" timestamptz NOT NULL DEFAULT now();
