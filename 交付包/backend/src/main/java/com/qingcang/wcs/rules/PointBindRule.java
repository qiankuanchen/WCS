package com.qingcang.wcs.rules;

import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.entity.MapPoint;

import java.util.Set;

/**
 * 作业点绑定规则（《04_业务规则》§3.1）
 * 纯函数，接口层与批量导入共用；不要在这里碰数据库
 */
public final class PointBindRule {

    /** 可绑定类型：禁行点与充电桩不可作为作业点 */
    public static final Set<String> BINDABLE_TYPES =
            Set.of("路径点", "库位点", "交接点", "工作站", "电梯口", "等待点");

    private PointBindRule() {}

    public static void checkBindable(MapPoint pt) {
        if (pt == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位不存在或不属于当前生效地图");
        }
        if (!BINDABLE_TYPES.contains(pt.getPointType())) {
            throw BizException.of(ErrCode.POINT_TYPE_NOT_BINDABLE,
                    "点位 " + pt.getCode() + " 类型为「" + pt.getPointType() + "」，不可作为作业点");
        }
        if (Boolean.TRUE.equals(pt.getDisabled())) {
            throw BizException.of(ErrCode.POINT_DISABLED,
                    "点位 " + pt.getCode() + " 已被禁用（检修停用），不可绑定");
        }
    }

    /** 允许一个作业点被多个库位共用：这里只做提示，不做阻断 */
    public static boolean isShared(int boundCount) {
        return boundCount > 1;
    }
}
