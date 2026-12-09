package com.qingcang.wcs.common;

import java.util.UUID;

/**
 * 业务单号工具：机器人任务号等需要全局唯一、且不暴露业务信息时使用 UID。
 * <p>
 * 格式为 32 位大写十六进制（UUID 去掉连字符），如 {@code 3F2504E04F8911D39A0C0305E82C3301}。
 * 选择无连字符大写是为了在日志、报表里对齐显示，且不会与 WCS 订单号（WCS 前缀）混淆。
 */
public final class Uid {

    private Uid() {
    }

    /** 生成一个 32 位大写 UID */
    public static String next() {
        return UUID.randomUUID().toString().replace("-", "").toUpperCase();
    }
}
