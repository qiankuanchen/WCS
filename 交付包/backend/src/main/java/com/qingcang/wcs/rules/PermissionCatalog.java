package com.qingcang.wcs.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限维护（P20）的菜单树与按钮矩阵静态目录。
 * 页面编码沿用原型 P 编号；权限码规则：菜单 MENU:P06，按钮 BTN:P06:CREATE。
 */
public final class PermissionCatalog {

    /** 按钮动作，顺序即矩阵列顺序 */
    public enum Action {
        VIEW("查看"), CREATE("新增"), EDIT("编辑"), DELETE("删除"),
        IMPORT("导入"), EXPORT("导出"), TOGGLE("启停"), RESET("重置密码");

        public final String label;

        Action(String label) {
            this.label = label;
        }
    }

    /** 页面定义：P 编号 + 名称 + 所属菜单组 + 该页实际具备的按钮 */
    public record Page(String code, String name, String group, List<Action> actions) {}

    private PermissionCatalog() {}

    private static final List<Action> CRUD = List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE);
    private static final List<Action> CRUD_TOGGLE =
            List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE, Action.TOGGLE);

    public static final List<Page> PAGES = List.of(
            new Page("P26", "运营仪表盘", "仪表盘", List.of(Action.VIEW, Action.EXPORT)),
            new Page("P21", "仓库管理", "仓库管理", CRUD_TOGGLE),
            new Page("P22", "库区管理", "仓库管理", CRUD_TOGGLE),
            new Page("P06", "库位台账", "库位管理", List.of(Action.VIEW, Action.CREATE, Action.EDIT,
                    Action.DELETE, Action.IMPORT, Action.EXPORT)),
            new Page("P28", "作业点绑定", "库位管理", List.of(Action.VIEW, Action.EDIT,
                    Action.IMPORT, Action.EXPORT)),
            new Page("P23", "货架类型", "库位管理", CRUD_TOGGLE),
            new Page("P24", "货架管理", "库位管理", CRUD_TOGGLE),
            new Page("P08", "库存管理", "库位管理", List.of(Action.VIEW, Action.EDIT, Action.EXPORT)),
            new Page("P17", "载具类型", "载具管理", CRUD_TOGGLE),
            new Page("P07", "载具维护", "载具管理", CRUD_TOGGLE),
            new Page("P01", "任务池", "任务管理", List.of(Action.VIEW, Action.CREATE, Action.EXPORT)),
            new Page("P02", "手动建单", "任务管理", List.of(Action.VIEW, Action.IMPORT)),
            new Page("P15", "机器人任务", "任务管理", List.of(Action.VIEW, Action.EDIT, Action.EXPORT)),
            new Page("P03", "作业日志查询", "日志管理", List.of(Action.VIEW, Action.EXPORT)),
            new Page("P29", "机器人状态上报日志", "日志管理", List.of(Action.VIEW, Action.EXPORT)),
            new Page("P04", "机器人管理", "设备管理", CRUD_TOGGLE),
            new Page("P12", "机器人型号", "设备管理", CRUD_TOGGLE),
            new Page("P27", "机器人目标对象配置", "设备管理", CRUD_TOGGLE),
            new Page("P05", "自身库配置", "设备管理", List.of(Action.VIEW, Action.CREATE, Action.EDIT,
                    Action.DELETE, Action.IMPORT)),
            new Page("P25", "充电桩类型", "设备管理", CRUD_TOGGLE),
            new Page("P11", "充电桩管理", "设备管理", CRUD_TOGGLE),
            new Page("P09", "地图版本管理", "地图管理", List.of(Action.VIEW, Action.CREATE,
                    Action.EDIT, Action.DELETE, Action.IMPORT)),
            new Page("P14", "中控地图", "地图管理", List.of(Action.VIEW)),
            new Page("P10", "调度策略设置", "调度策略", List.of(Action.VIEW, Action.EDIT)),
            new Page("P13", "智能充电配置", "调度策略", CRUD_TOGGLE),
            new Page("P18", "用户维护", "系统维护",
                    List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE, Action.TOGGLE, Action.RESET)),
            new Page("P19", "角色维护", "系统维护", CRUD_TOGGLE),
            new Page("P20", "权限维护", "系统维护", List.of(Action.VIEW, Action.EDIT))
    );

    /** 侧边栏菜单树：一级分组 → 子项（设备管理下还有二级分组） */
    public static List<Map<String, Object>> menuTree() {
        List<Map<String, Object>> tree = new ArrayList<>();
        tree.add(group("仪表盘", leaf("P26", "运营仪表盘")));
        tree.add(group("仓库管理", leaf("P21", "仓库管理"), leaf("P22", "库区管理")));
        tree.add(group("库位管理", leaf("P06", "库位台账"), leaf("P28", "作业点绑定"),
                leaf("P23", "货架类型"), leaf("P24", "货架管理"), leaf("P08", "库存管理")));
        tree.add(group("载具管理", leaf("P17", "载具类型"), leaf("P07", "载具维护")));
        tree.add(group("任务管理", leaf("P01", "任务池"), leaf("P02", "手动建单"), leaf("P15", "机器人任务")));
        tree.add(group("日志管理", leaf("P03", "作业日志查询"), leaf("P29", "机器人状态上报日志")));
        tree.add(groupWithSubs("设备管理",
                group("机器人", leaf("P04", "机器人管理"), leaf("P12", "机器人型号"),
                        leaf("P27", "机器人目标对象配置"), leaf("P05", "自身库配置")),
                group("充电桩", leaf("P25", "充电桩类型"), leaf("P11", "充电桩管理"))));
        tree.add(group("地图管理", leaf("P09", "地图版本管理"), leaf("P14", "中控地图")));
        tree.add(group("调度策略", leaf("P10", "调度策略设置"), leaf("P13", "智能充电配置")));
        tree.add(group("系统维护", leaf("P18", "用户维护"), leaf("P19", "角色维护"), leaf("P20", "权限维护")));
        return tree;
    }

    private static Map<String, Object> group(String name, Map<String, Object>... children) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("children", List.of(children));
        return m;
    }

    private static Map<String, Object> groupWithSubs(String name, Map<String, Object>... subs) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("children", List.of(subs));
        return m;
    }

    private static Map<String, Object> leaf(String code, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("name", name);
        return m;
    }

    /** 全量权限码：菜单 + 按钮 */
    public static List<String> allCodes() {
        List<String> codes = new ArrayList<>();
        for (Page p : PAGES) {
            codes.add("MENU:" + p.code());
        }
        for (Page p : PAGES) {
            for (Action a : p.actions()) {
                codes.add("BTN:" + p.code() + ":" + a.name());
            }
        }
        return codes;
    }

    public static String menuCode(String pageCode) {
        return "MENU:" + pageCode;
    }

    public static String btnCode(String pageCode, Action a) {
        return "BTN:" + pageCode + ":" + a.name();
    }
}
