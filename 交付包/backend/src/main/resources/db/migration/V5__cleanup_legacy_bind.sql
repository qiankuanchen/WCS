-- =====================================================================
-- V5：清理改造前的模糊绑定（带备份）
-- 背景：V3 之前库位只有 point_code + face（左面/右面），没有巷道概念，
--       这些绑定是「一列多层共用一个点位」的旧口径，无法确认左右作业面语义。
--       它们会让新口径的「按点位聚合左右库位」出现串位（例如 A 货架库位混进 B 货架点位）。
-- 处理：先把旧绑定快照到备份表，再清空，由巷道模板重新生成准确绑定。
-- 判据：point_code 非空 且 aisle_code 为空（新的模板绑定一定会写 aisle_code）。
-- =====================================================================

CREATE TABLE IF NOT EXISTS t_loc_bind_legacy_bak (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  loc_code      VARCHAR(32)  NOT NULL COMMENT '库位编码',
  shelf_code    VARCHAR(16)           COMMENT '货架编码',
  layer         INT,
  col           INT,
  point_code    VARCHAR(16)           COMMENT '旧绑定点位',
  work_side     VARCHAR(8)            COMMENT 'V3 从 face 映射的作业面',
  point_bind_at DATETIME,
  point_bind_by VARCHAR(32),
  backed_up_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_bak_loc (loc_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业点绑定改造前的历史数据备份';

INSERT INTO t_loc_bind_legacy_bak (loc_code, shelf_code, layer, col, point_code, work_side, point_bind_at, point_bind_by)
SELECT code, shelf_code, layer, col, point_code, work_side, point_bind_at, point_bind_by
FROM t_location
WHERE point_code IS NOT NULL AND point_code <> '' AND (aisle_code IS NULL OR aisle_code = '');

UPDATE t_location
SET point_code = NULL, work_side = NULL, aisle_code = NULL,
    point_bind_at = NULL, point_bind_by = NULL, bind_invalid = b'0'
WHERE point_code IS NOT NULL AND point_code <> '' AND (aisle_code IS NULL OR aisle_code = '');
