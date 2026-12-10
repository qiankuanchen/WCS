-- =====================================================================
-- V37：地图版本增加画布尺寸
--
-- 背景：
--   中控地图的画布宽高一直写死在后端 VO 默认值（1100 × 780），
--   现场把点位布到边界外侧就「超画布」—— 既看不到也点不到，
--   而且没有任何入口能把画布改大。
-- 处理：
--   1) t_map_version 增加 canvas_w / canvas_h，按版本各自维护；
--   2) 存量版本按现有图元范围自动撑开（最大坐标 + 100 边距，至少 1100×780）。
-- 幂等：ADD COLUMN IF NOT EXISTS；UPDATE 只在画布小于内容时放大。
-- =====================================================================

ALTER TABLE t_map_version
  ADD COLUMN IF NOT EXISTS canvas_w INT NOT NULL DEFAULT 1100 COMMENT '画布宽（地图坐标，px）',
  ADD COLUMN IF NOT EXISTS canvas_h INT NOT NULL DEFAULT 780 COMMENT '画布高（地图坐标，px）';

-- 存量：按点位 / 区域的实际范围撑开画布，避免元素落在画布外
UPDATE t_map_version v
   SET v.canvas_w = GREATEST(
         v.canvas_w,
         IFNULL((SELECT MAX(p.x + 100) FROM t_map_point p WHERE p.map_version_id = v.id), 0),
         IFNULL((SELECT MAX(z.x + z.w + 100) FROM t_map_zone z WHERE z.map_version_id = v.id), 0),
         1100),
       v.canvas_h = GREATEST(
         v.canvas_h,
         IFNULL((SELECT MAX(p.y + 100) FROM t_map_point p WHERE p.map_version_id = v.id), 0),
         IFNULL((SELECT MAX(z.y + z.h + 100) FROM t_map_zone z WHERE z.map_version_id = v.id), 0),
         780);
