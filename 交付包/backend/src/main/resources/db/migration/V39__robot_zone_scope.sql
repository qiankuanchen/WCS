-- =====================================================================
-- V39：机器人增加「所属库区」范围
--
-- 背景：
--   t_robot 原来只挂在仓库（warehouse_code）下，没有库区（t_zone）维度。
--   实际调度里一台车只负责某些库区（如 A 拣选区 + 缓冲），
--   也可能全仓通吃，因此需要「全部库区 / 指定若干库区」两种口径。
-- 处理：
--   zone_scope 存 ALL 或逗号分隔的库区编码，默认 ALL（保持存量行为不变）。
-- 幂等：ADD COLUMN IF NOT EXISTS。
-- =====================================================================

ALTER TABLE t_robot
  ADD COLUMN IF NOT EXISTS zone_scope VARCHAR(255) NOT NULL DEFAULT 'ALL'
    COMMENT '库区范围：ALL=全部库区；否则为逗号分隔的库区编码（t_zone.code）';
