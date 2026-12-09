package com.qingcang.wcs.common;

/** 错误码：与《02_接口契约》x-error-codes 一一对应，前端按此做提示映射 */
public final class ErrCode {
    private ErrCode() {}

    public static final int OK = 0;
    public static final int PARAM_INVALID = 1001;

    public static final int WH_NOT_FOUND = 2004;
    public static final int WH_CODE_EXISTS = 2005;
    public static final int WH_HAS_ACTIVE_ZONE = 2006;
    public static final int WH_HAS_ZONE = 2007;

    public static final int LOC_NOT_FOUND = 2001;
    public static final int LOC_CODE_EXISTS = 2002;
    public static final int LOC_HAS_STOCK_OR_TASK = 2003;

    public static final int POINT_NOT_FOUND = 3001;
    public static final int POINT_TYPE_NOT_BINDABLE = 3002;
    public static final int POINT_DISABLED = 3003;
    public static final int NO_ACTIVE_MAP = 3004;

    public static final int PILE_STATE_ILLEGAL = 4001;
    public static final int PILE_NOT_AVAILABLE = 4002;

    public static final int MAP_VERSION_DELETE_ACTIVE = 4005;
    public static final int MAP_VERSION_MULTI_ACTIVE = 4006;

    // ---- 以下为第二轮补充：契约未定义，按模块号段顺延（同步登记到关系对齐表）----
    public static final int ZONE_NOT_FOUND = 2010;
    public static final int ZONE_CODE_EXISTS = 2011;
    public static final int ZONE_HAS_SHELF = 2012;
    public static final int ZONE_HAS_LOCATION = 2013;

    public static final int SHELF_NOT_FOUND = 2020;
    public static final int SHELF_CODE_EXISTS = 2021;
    public static final int SHELF_HAS_LOCATION = 2022;

    public static final int MODEL_NOT_FOUND = 2030;
    public static final int MODEL_CODE_EXISTS = 2031;
    public static final int MODEL_IN_USE = 2032;

    public static final int POINT_CODE_EXISTS = 3005;
    public static final int POINT_STATE_ILLEGAL = 3006;

    public static final int PILE_NOT_FOUND = 4010;
    public static final int PILE_CODE_EXISTS = 4011;
    public static final int PILE_CHARGING = 4012;

    public static final int ROBOT_NOT_FOUND = 4020;
    public static final int ROBOT_SN_EXISTS = 4021;
    public static final int ROBOT_BUSY = 4022;

    public static final int MAP_VERSION_NOT_FOUND = 4040;
    public static final int MAP_VERSION_EXISTS = 4041;
    public static final int MAP_VERSION_HAS_POINT = 4042;
    public static final int MAP_LINE_NOT_FOUND = 4045;
    public static final int MAP_LINE_EXISTS = 4046;
    public static final int MAP_ZONE_NOT_FOUND = 4047;
    public static final int MAP_ZONE_FIXED = 4048;
    public static final int MAP_LAYOUT_ILLEGAL = 4049;

    public static final int CARRIER_TYPE_NOT_FOUND = 2050;
    public static final int CARRIER_TYPE_CODE_EXISTS = 2051;
    public static final int CARRIER_TYPE_IN_USE = 2052;

    public static final int CARRIER_NOT_FOUND = 2060;
    public static final int CARRIER_CODE_EXISTS = 2061;
    public static final int CARRIER_BUSY = 2062;
    public static final int CARRIER_HAS_STOCK = 2063;

    public static final int STOCK_NOT_FOUND = 2070;

    public static final int ROBOT_MODEL_NOT_FOUND = 2080;
    public static final int ROBOT_MODEL_CODE_EXISTS = 2081;
    public static final int ROBOT_MODEL_IN_USE = 2082;
    public static final int ROBOT_TARGET_NOT_FOUND = 2083;
    public static final int ROBOT_TARGET_EXISTS = 2084;

    public static final int USER_NOT_FOUND = 2090;
    public static final int USER_ACCOUNT_EXISTS = 2091;
    public static final int USER_ADMIN_PROTECTED = 2092;

    public static final int ROLE_NOT_FOUND = 2095;
    public static final int ROLE_CODE_EXISTS = 2096;
    public static final int ROLE_IN_USE = 2097;

    public static final int TASK_NOT_FOUND = 2100;
    public static final int TASK_NO_EXISTS = 2101;
    public static final int TASK_ALREADY_CLOSED = 2102;
    public static final int ROBOT_TASK_NOT_FOUND = 2105;
    public static final int ROBOT_TASK_CLOSED = 2106;
    public static final int ROBOT_TASK_ROBOT_BUSY = 2107;
    public static final int IMPORT_BATCH_EXISTS = 2110;
    public static final int SELF_SLOT_NOT_FOUND = 2115;
    public static final int SELF_SLOT_OCCUPIED = 2116;

    public static final int NO_PERMISSION = 4030;
    public static final int API_NOT_FOUND = 4044;
    public static final int CONCURRENT_MODIFIED = 4090;
    public static final int SYSTEM_ERROR = 5000;
}
