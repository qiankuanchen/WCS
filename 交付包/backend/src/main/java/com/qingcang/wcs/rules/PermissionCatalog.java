package com.qingcang.wcs.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限维护（P20）的菜单树与按钮矩阵静态目录。
 * <p>
 * 命名口径：页面名、菜单分组名必须与前端侧边栏（{@code layout/AppLayout.vue}）完全一致，
 * 右侧按钮集合必须与页面实际渲染的按钮一致；改菜单或按钮时同步改这里。
 * <p>
 * 权限码规则：菜单 {@code MENU:P06}，按钮 {@code BTN:P06:CREATE}。
 * P 编号沿用原型；P30/P31/P32 为后期新增页面（原型中无对应 P 号）。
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

    /** 菜单分组名，与 AppLayout 一级菜单逐字一致 */
    public static final String G_DASHBOARD = "仪表盘";
    public static final String G_WAREHOUSE = "仓库管理";
    public static final String G_LOCATION = "库位与货架";
    public static final String G_CARRIER = "载具管理";
    public static final String G_TASK = "任务管理";
    public static final String G_POLICY = "策略配置库";
    public static final String G_DEVICE = "设备管理";
    public static final String G_MAP = "地图管理";
    public static final String G_LOG = "日志管理";
    public static final String G_SYSTEM = "系统维护";

    public static final List<Page> PAGES = List.of(
            new Page("P26", "运营仪表盘", G_DASHBOARD, List.of(Action.VIEW)),
            new Page("P21", "仓库管理", G_WAREHOUSE, CRUD_TOGGLE),
            new Page("P22", "库区管理", G_WAREHOUSE, CRUD_TOGGLE),
            new Page("P06", "库位管理", G_LOCATION, CRUD),
            new Page("P28", "作业点绑定", G_LOCATION,
                    List.of(Action.VIEW, Action.EDIT, Action.DELETE, Action.IMPORT, Action.EXPORT)),
            new Page("P23", "货架类型", G_LOCATION, CRUD),
            new Page("P24", "货架管理", G_LOCATION, CRUD_TOGGLE),
            new Page("P08", "库存管理", G_LOCATION, List.of(Action.VIEW, Action.EDIT, Action.EXPORT)),
            new Page("P17", "载具类型", G_CARRIER, CRUD),
            new Page("P07", "载具维护", G_CARRIER, CRUD),
            new Page("P01", "任务池", G_TASK, List.of(Action.VIEW, Action.EDIT)),
            new Page("P02", "手动建单", G_TASK, List.of(Action.VIEW, Action.CREATE, Action.IMPORT)),
            new Page("P15", "机器人任务", G_TASK, List.of(Action.VIEW, Action.EDIT)),
            new Page("P10", "基础策略配置", G_POLICY, List.of(Action.VIEW, Action.EDIT)),
            new Page("P13", "智能充电配置", G_POLICY, CRUD_TOGGLE),
            new Page("P03", "作业日志查询", G_LOG, List.of(Action.VIEW)),
            new Page("P29", "机器人状态上报日志", G_LOG, List.of(Action.VIEW, Action.EXPORT)),
            new Page("P30", "绑定日志", G_LOG, List.of(Action.VIEW)),
            new Page("P31", "接口交互记录", G_LOG, List.of(Action.VIEW, Action.EDIT)),
            new Page("P32", "库存快照记录", G_LOG,
                    List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE, Action.EXPORT)),
            new Page("P04", "机器人管理", G_DEVICE, CRUD_TOGGLE),
            new Page("P12", "机器人型号", G_DEVICE, CRUD),
            new Page("P27", "机器人目标对象配置", G_DEVICE, CRUD_TOGGLE),
            new Page("P05", "自身库配置", G_DEVICE, CRUD),
            new Page("P25", "充电桩类型", G_DEVICE, CRUD),
            new Page("P11", "充电桩管理", G_DEVICE, CRUD_TOGGLE),
            new Page("P09", "地图版本管理", G_MAP,
                    List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE,
                            Action.IMPORT, Action.TOGGLE)),
            new Page("P14", "中控地图", G_MAP, List.of(Action.VIEW, Action.EDIT)),
            new Page("P18", "用户维护", G_SYSTEM,
                    List.of(Action.VIEW, Action.CREATE, Action.EDIT, Action.DELETE, Action.TOGGLE, Action.RESET)),
            new Page("P19", "角色维护", G_SYSTEM, CRUD),
            new Page("P20", "权限维护", G_SYSTEM, List.of(Action.VIEW, Action.EDIT))
    );

    /** 侧边栏菜单树：顺序与 AppLayout 一致，设备管理下分机器人 / 充电桩 */
    public static List<Map<String, Object>> menuTree() {
        List<Map<String, Object>> tree = new ArrayList<>();
        tree.add(group(G_DASHBOARD, leaf("P26", "运营仪表盘")));
        tree.add(group(G_WAREHOUSE, leaf("P21", "仓库管理"), leaf("P22", "库区管理")));
        tree.add(group(G_LOCATION, leaf("P06", "库位管理"), leaf("P28", "作业点绑定"),
                leaf("P23", "货架类型"), leaf("P24", "货架管理"), leaf("P08", "库存管理")));
        tree.add(group(G_CARRIER, leaf("P17", "载具类型"), leaf("P07", "载具维护")));
        tree.add(group(G_TASK, leaf("P01", "任务池"), leaf("P02", "手动建单"), leaf("P15", "机器人任务")));
        tree.add(group(G_POLICY, leaf("P10", "基础策略配置"), leaf("P13", "智能充电配置")));
        tree.add(groupWithSubs(G_DEVICE,
                group("机器人", leaf("P04", "机器人管理"), leaf("P12", "机器人型号"),
                        leaf("P27", "机器人目标对象配置"), leaf("P05", "自身库配置")),
                group("充电桩", leaf("P25", "充电桩类型"), leaf("P11", "充电桩管理"))));
        tree.add(group(G_MAP, leaf("P09", "地图版本管理"), leaf("P14", "中控地图")));
        tree.add(group(G_LOG, leaf("P03", "作业日志查询"), leaf("P29", "机器人状态上报日志"),
                leaf("P30", "绑定日志"), leaf("P31", "接口交互记录"), leaf("P32", "库存快照记录")));
        tree.add(group(G_SYSTEM, leaf("P18", "用户维护"), leaf("P19", "角色维护"), leaf("P20", "权限维护")));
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
            codes.add(menuCode(p.code()));
        }
        for (Page p : PAGES) {
            for (Action a : p.actions()) {
                codes.add(btnCode(p.code(), a));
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

    public static Page page(String code) {
        for (Page p : PAGES) {
            if (p.code().equals(code)) {
                return p;
            }
        }
        return null;
    }
}
