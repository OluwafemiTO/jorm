ALTER TABLE "articles" ADD COLUMN "body" text;

ALTER TABLE "articles" ADD COLUMN "views" integer NOT NULL DEFAULT 0;

-- WARNING: destructive, deletes the data in articles.content
ALTER TABLE "articles" DROP COLUMN "content";
