ALTER TABLE "posts" RENAME TO "articles";
ALTER TABLE "articles" RENAME CONSTRAINT "pk_posts" TO "pk_articles";
ALTER TABLE "articles" RENAME CONSTRAINT "fk_posts_author_id" TO "fk_articles_author_id";
ALTER INDEX "ix_posts_author_id" RENAME TO "ix_articles_author_id";
