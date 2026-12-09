-- =====================================================================
-- V20：充电桩 ↔ 地图点位 绑定修复
-- 问题：t_pile.point_code 存的是 CW0001 ~ CW0006，而 t_map_point 里充电桩点位的
--       实际编码是 c5cmoR / q6qcXt / D4wFoq / PRGd9o / L1BRrT（地图版本 MAP-V12 生效中）。
--       两边对不上，导致「中控地图充电桩点位 ↔ 充电桩管理」的在线/离线联动无法生效。
-- 处理：按名称语义把能对应的桩重新绑定到真实点位；对不上的解绑（NULL），
--       由现场在中控地图补点位后再绑定，不凭空造地图拓扑。
-- =====================================================================

-- A 区 01 号桩 → A 区充电桩 1 号位
UPDATE t_pile SET point_code = 'c5cmoR' WHERE code = 'PILE-A01';
-- A 区 02 号桩 → A 区充电桩 2 号位
UPDATE t_pile SET point_code = 'q6qcXt' WHERE code = 'PILE-A02';
-- B 区 01 号桩 → B 区充电桩 1 号位
UPDATE t_pile SET point_code = 'D4wFoq' WHERE code = 'PILE-B01';

-- 地图上没有对应点位的桩：先解绑，避免指向不存在的点位
UPDATE t_pile SET point_code = NULL WHERE code IN ('PILE-A03', 'PILE-B02', 'PILE-C01');
