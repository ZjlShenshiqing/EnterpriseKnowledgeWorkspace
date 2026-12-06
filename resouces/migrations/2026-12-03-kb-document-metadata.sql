SET @kb_metadata_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'kb_document' AND column_name = 'metadata'),
    'SELECT 1', 'ALTER TABLE kb_document ADD COLUMN metadata LONGTEXT NULL COMMENT ''文档扩展元数据''');
PREPARE kb_metadata_stmt FROM @kb_metadata_ddl;
EXECUTE kb_metadata_stmt;
DEALLOCATE PREPARE kb_metadata_stmt;

SET @kb_filter_tags_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'kb_document' AND column_name = 'filter_tags'),
    'SELECT 1', 'ALTER TABLE kb_document ADD COLUMN filter_tags LONGTEXT NULL COMMENT ''检索过滤标签''');
PREPARE kb_filter_tags_stmt FROM @kb_filter_tags_ddl;
EXECUTE kb_filter_tags_stmt;
DEALLOCATE PREPARE kb_filter_tags_stmt;
