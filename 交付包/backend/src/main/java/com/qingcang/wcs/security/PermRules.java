package com.qingcang.wcs.security;

import org.springframework.util.AntPathMatcher;

import java.util.List;

/**
 * 接口 → 权限点映射（写操作）。
 * <p>
 * 只拦「会改数据」的接口：GET 保持登录即可访问，避免跨页面的下拉/选项查询
 * 因菜单授权被误伤；页面可见性由前端菜单与路由守卫控制。
 * <p>
 * 规则按顺序匹配，先具体后通配。新增写接口时在这里登记，否则默认放行。
 */
public final class PermRules {

    public record Rule(String method, String pattern, String code) {}

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private static final List<Rule> RULES = List.of(
            // ---------- 仓库 / 库区 ----------
            new Rule("POST", "/api/v1/warehouses/batch-delete", "BTN:P21:DELETE"),
            new Rule("POST", "/api/v1/warehouses", "BTN:P21:CREATE"),
            new Rule("PUT", "/api/v1/warehouses/**", "BTN:P21:EDIT"),
            new Rule("PATCH", "/api/v1/warehouses/**", "BTN:P21:TOGGLE"),
            new Rule("DELETE", "/api/v1/warehouses/**", "BTN:P21:DELETE"),

            new Rule("POST", "/api/v1/zones/batch-delete", "BTN:P22:DELETE"),
            new Rule("POST", "/api/v1/zones", "BTN:P22:CREATE"),
            new Rule("PUT", "/api/v1/zones/**", "BTN:P22:EDIT"),
            new Rule("PATCH", "/api/v1/zones/**", "BTN:P22:TOGGLE"),
            new Rule("DELETE", "/api/v1/zones/**", "BTN:P22:DELETE"),

            // ---------- 作业点绑定（先于库位的 /locations/** 通配） ----------
            new Rule("POST", "/api/v1/loc-point-binds:batch-delete", "BTN:P28:DELETE"),
            new Rule("POST", "/api/v1/loc-point-binds:generate", "BTN:P28:EDIT"),
            new Rule("POST", "/api/v1/loc-point-binds:import", "BTN:P28:IMPORT"),
            new Rule("POST", "/api/v1/locations/points:batch-bind", "BTN:P28:EDIT"),
            new Rule("POST", "/api/v1/locations/points:batch-unbind", "BTN:P28:EDIT"),
            new Rule("POST", "/api/v1/locations/points:import", "BTN:P28:IMPORT"),
            new Rule("PUT", "/api/v1/locations/*/point", "BTN:P28:EDIT"),
            new Rule("DELETE", "/api/v1/locations/*/point", "BTN:P28:EDIT"),

            // ---------- 库位 ----------
            new Rule("POST", "/api/v1/locations/generate", "BTN:P06:CREATE"),
            new Rule("POST", "/api/v1/locations/batch-delete", "BTN:P06:DELETE"),
            new Rule("POST", "/api/v1/locations", "BTN:P06:CREATE"),
            new Rule("PUT", "/api/v1/locations/**", "BTN:P06:EDIT"),
            new Rule("DELETE", "/api/v1/locations/**", "BTN:P06:DELETE"),

            // ---------- 货架 / 货架类型 ----------
            new Rule("POST", "/api/v1/shelves/batch-delete", "BTN:P24:DELETE"),
            new Rule("POST", "/api/v1/shelves/batch", "BTN:P24:CREATE"),
            new Rule("POST", "/api/v1/shelves", "BTN:P24:CREATE"),
            new Rule("PUT", "/api/v1/shelves/**", "BTN:P24:EDIT"),
            new Rule("PATCH", "/api/v1/shelves/**", "BTN:P24:TOGGLE"),
            new Rule("DELETE", "/api/v1/shelves/**", "BTN:P24:DELETE"),

            new Rule("POST", "/api/v1/shelf-models/batch-delete", "BTN:P23:DELETE"),
            new Rule("POST", "/api/v1/shelf-models", "BTN:P23:CREATE"),
            new Rule("PUT", "/api/v1/shelf-models/**", "BTN:P23:EDIT"),
            new Rule("DELETE", "/api/v1/shelf-models/**", "BTN:P23:DELETE"),

            // ---------- 库存 ----------
            new Rule("POST", "/api/v1/stocks/adjust", "BTN:P08:EDIT"),

            // ---------- 载具 / 载具类型 ----------
            new Rule("POST", "/api/v1/carrier-types/batch-delete", "BTN:P17:DELETE"),
            new Rule("POST", "/api/v1/carrier-types", "BTN:P17:CREATE"),
            new Rule("PUT", "/api/v1/carrier-types/**", "BTN:P17:EDIT"),
            new Rule("DELETE", "/api/v1/carrier-types/**", "BTN:P17:DELETE"),

            new Rule("POST", "/api/v1/carriers/batch-generate", "BTN:P07:CREATE"),
            new Rule("POST", "/api/v1/carriers/batch-delete", "BTN:P07:DELETE"),
            new Rule("POST", "/api/v1/carriers", "BTN:P07:CREATE"),
            new Rule("PUT", "/api/v1/carriers/**", "BTN:P07:EDIT"),
            new Rule("PATCH", "/api/v1/carriers/**", "BTN:P07:EDIT"),
            new Rule("DELETE", "/api/v1/carriers/**", "BTN:P07:DELETE"),

            // ---------- 任务 ----------
            new Rule("POST", "/api/v1/tasks/import", "BTN:P02:IMPORT"),
            new Rule("POST", "/api/v1/tasks/cancel-batch", "BTN:P01:EDIT"),
            new Rule("POST", "/api/v1/tasks/batches", "BTN:P02:CREATE"),
            new Rule("POST", "/api/v1/tasks/*/cancel", "BTN:P01:EDIT"),
            new Rule("POST", "/api/v1/tasks", "BTN:P02:CREATE"),

            new Rule("POST", "/api/v1/robot-tasks/batch-action", "BTN:P15:EDIT"),
            new Rule("PATCH", "/api/v1/robot-tasks/**", "BTN:P15:EDIT"),

            // ---------- 策略 ----------
            new Rule("PUT", "/api/v1/policy/dispatch", "BTN:P10:EDIT"),
            new Rule("POST", "/api/v1/policy/dispatch/**", "BTN:P10:EDIT"),
            new Rule("POST", "/api/v1/dispatch-engine/run", "BTN:P10:EDIT"),
            new Rule("PATCH", "/api/v1/dispatch-engine/**", "BTN:P10:EDIT"),

            new Rule("POST", "/api/v1/charge-rules/batch-delete", "BTN:P13:DELETE"),
            new Rule("POST", "/api/v1/charge-rules", "BTN:P13:CREATE"),
            new Rule("PUT", "/api/v1/charge-rules/**", "BTN:P13:EDIT"),
            new Rule("PATCH", "/api/v1/charge-rules/**", "BTN:P13:TOGGLE"),
            new Rule("DELETE", "/api/v1/charge-rules/**", "BTN:P13:DELETE"),

            // ---------- 日志类 ----------
            new Rule("POST", "/api/v1/api-logs/*/retry", "BTN:P31:EDIT"),
            new Rule("POST", "/api/v1/stock-snapshots/generate", "BTN:P32:CREATE"),
            new Rule("PUT", "/api/v1/stock-snapshots/config", "BTN:P32:EDIT"),
            new Rule("DELETE", "/api/v1/stock-snapshots/**", "BTN:P32:DELETE"),

            // ---------- 设备 ----------
            new Rule("POST", "/api/v1/robots/estop-all", "BTN:P04:EDIT"),
            new Rule("POST", "/api/v1/robots/*/command", "BTN:P04:EDIT"),
            new Rule("POST", "/api/v1/robots/batch-delete", "BTN:P04:DELETE"),
            new Rule("POST", "/api/v1/robots", "BTN:P04:CREATE"),
            new Rule("PUT", "/api/v1/robots/**", "BTN:P04:EDIT"),
            new Rule("PATCH", "/api/v1/robots/**", "BTN:P04:TOGGLE"),
            new Rule("DELETE", "/api/v1/robots/**", "BTN:P04:DELETE"),

            new Rule("POST", "/api/v1/robot-models/batch-delete", "BTN:P12:DELETE"),
            new Rule("POST", "/api/v1/robot-models", "BTN:P12:CREATE"),
            new Rule("PUT", "/api/v1/robot-models/**", "BTN:P12:EDIT"),
            new Rule("DELETE", "/api/v1/robot-models/**", "BTN:P12:DELETE"),

            new Rule("POST", "/api/v1/robot-targets/batch-delete", "BTN:P27:DELETE"),
            new Rule("POST", "/api/v1/robot-targets", "BTN:P27:CREATE"),
            new Rule("PUT", "/api/v1/robot-targets/**", "BTN:P27:EDIT"),
            new Rule("PATCH", "/api/v1/robot-targets/**", "BTN:P27:TOGGLE"),
            new Rule("DELETE", "/api/v1/robot-targets/**", "BTN:P27:DELETE"),

            new Rule("POST", "/api/v1/self-slots/batch-delete", "BTN:P05:DELETE"),
            new Rule("POST", "/api/v1/self-slots/generate", "BTN:P05:CREATE"),
            new Rule("POST", "/api/v1/self-slots", "BTN:P05:CREATE"),
            new Rule("PUT", "/api/v1/self-slots/**", "BTN:P05:EDIT"),
            new Rule("DELETE", "/api/v1/self-slots/**", "BTN:P05:DELETE"),

            new Rule("POST", "/api/v1/pile-types/batch-delete", "BTN:P25:DELETE"),
            new Rule("POST", "/api/v1/pile-types", "BTN:P25:CREATE"),
            new Rule("PUT", "/api/v1/pile-types/**", "BTN:P25:EDIT"),
            new Rule("DELETE", "/api/v1/pile-types/**", "BTN:P25:DELETE"),

            new Rule("POST", "/api/v1/piles/batch-delete", "BTN:P11:DELETE"),
            new Rule("POST", "/api/v1/piles", "BTN:P11:CREATE"),
            new Rule("PUT", "/api/v1/piles/*/state", "BTN:P11:TOGGLE"),
            new Rule("PUT", "/api/v1/piles/**", "BTN:P11:EDIT"),
            new Rule("DELETE", "/api/v1/piles/**", "BTN:P11:DELETE"),

            // ---------- 地图 ----------
            new Rule("POST", "/api/v1/map-versions/upload", "BTN:P09:IMPORT"),
            new Rule("POST", "/api/v1/map-versions/batch-delete", "BTN:P09:DELETE"),
            new Rule("POST", "/api/v1/map-versions/*:activate", "BTN:P09:TOGGLE"),
            new Rule("POST", "/api/v1/map-versions/*:deactivate", "BTN:P09:TOGGLE"),
            new Rule("POST", "/api/v1/map-versions", "BTN:P09:CREATE"),
            new Rule("DELETE", "/api/v1/map-versions/**", "BTN:P09:DELETE"),

            new Rule("PUT", "/api/v1/map-console/**", "BTN:P14:EDIT"),
            new Rule("POST", "/api/v1/map-console/**", "BTN:P14:EDIT"),

            new Rule("POST", "/api/v1/map-points", "BTN:P14:CREATE"),
            new Rule("PUT", "/api/v1/map-points/**", "BTN:P14:EDIT"),
            new Rule("PATCH", "/api/v1/map-points/**", "BTN:P14:TOGGLE"),
            new Rule("DELETE", "/api/v1/map-points/**", "BTN:P14:DELETE"),

            // ---------- 系统维护 ----------
            new Rule("POST", "/api/v1/users/batch-delete", "BTN:P18:DELETE"),
            new Rule("POST", "/api/v1/users/*/reset-password", "BTN:P18:RESET"),
            new Rule("POST", "/api/v1/users", "BTN:P18:CREATE"),
            new Rule("PUT", "/api/v1/users/**", "BTN:P18:EDIT"),
            new Rule("PATCH", "/api/v1/users/**", "BTN:P18:TOGGLE"),
            new Rule("DELETE", "/api/v1/users/**", "BTN:P18:DELETE"),

            new Rule("POST", "/api/v1/roles/batch-delete", "BTN:P19:DELETE"),
            new Rule("POST", "/api/v1/roles", "BTN:P19:CREATE"),
            new Rule("PUT", "/api/v1/roles/**", "BTN:P19:EDIT"),
            new Rule("DELETE", "/api/v1/roles/**", "BTN:P19:DELETE"),

            new Rule("PUT", "/api/v1/permissions/roles/**", "BTN:P20:EDIT")
    );

    private PermRules() {}

    /** 命中返回权限码；未登记返回 null（放行） */
    public static String resolve(String method, String path) {
        for (Rule r : RULES) {
            if (r.method().equalsIgnoreCase(method) && MATCHER.match(r.pattern(), path)) {
                return r.code();
            }
        }
        return null;
    }
}
