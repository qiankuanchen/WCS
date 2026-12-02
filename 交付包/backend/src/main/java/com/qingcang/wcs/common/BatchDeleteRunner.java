package com.qingcang.wcs.common;

import com.qingcang.wcs.dto.BatchDeleteReq;

import java.util.List;
import java.util.function.Consumer;

/**
 * 批量删除执行器：逐条调用各模块现有的单条删除逻辑。
 * 单条失败（被引用、状态不允许、不存在）只记入失败明细，不影响其它行。
 * 这样各模块的删除守卫无需重写，批量与单条口径天然一致。
 */
public final class BatchDeleteRunner {

    private BatchDeleteRunner() {}

    public static BatchDeleteReq.Result run(List<String> codes, Consumer<String> deleter) {
        BatchDeleteReq.Result result = new BatchDeleteReq.Result();
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank()).distinct().toList();
        result.setTotal(distinct.size());
        int ok = 0;
        for (String code : distinct) {
            try {
                deleter.accept(code);
                ok++;
            } catch (BizException e) {
                result.addFail(code, e.getMessage());
            } catch (RuntimeException e) {
                result.addFail(code, "删除失败：" + e.getMessage());
            }
        }
        result.setSuccessCount(ok);
        result.setFailCount(distinct.size() - ok);
        return result;
    }
}
