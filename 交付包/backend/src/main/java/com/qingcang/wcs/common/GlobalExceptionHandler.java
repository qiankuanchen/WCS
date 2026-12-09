package com.qingcang.wcs.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ApiResult<Void> onBiz(BizException e) {
        return ApiResult.fail(e.getCode(), e.getMessage());
    }

    /** @ModelAttribute / query 对象绑定失败 */
    @ExceptionHandler(BindException.class)
    public ApiResult<Void> onValid(BindException e) {
        return ApiResult.fail(ErrCode.PARAM_INVALID, fieldMessage(e.getBindingResult()));
    }

    /** @RequestBody + @Valid 校验失败 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResult<Void> onBodyValid(MethodArgumentNotValidException e) {
        return ApiResult.fail(ErrCode.PARAM_INVALID, fieldMessage(e.getBindingResult()));
    }

    /** 请求体不是合法 JSON 或字段类型无法反序列化 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResult<Void> onUnreadable(HttpMessageNotReadableException e) {
        return ApiResult.fail(ErrCode.PARAM_INVALID, "请求体格式不正确");
    }

    /** 必填 query 缺失、类型转换失败（如 page=abc） */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ApiResult<Void> onParam(Exception e) {
        return ApiResult.fail(ErrCode.PARAM_INVALID, "请求参数不正确");
    }

    /** 路径不存在（例如访问已下线的接口），不应记成系统异常 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ApiResult<Void> onNotFound(NoResourceFoundException e) {
        return ApiResult.fail(ErrCode.API_NOT_FOUND, "接口不存在：/" + e.getResourcePath());
    }

    @ExceptionHandler(Exception.class)
    public ApiResult<Void> onOther(Exception e) {
        log.error("unhandled error", e);
        return ApiResult.fail(ErrCode.SYSTEM_ERROR, "系统异常：" + e.getClass().getSimpleName());
    }

    private String fieldMessage(BindingResult result) {
        String msg = result.getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .collect(Collectors.joining("；"));
        return msg.isEmpty() ? "参数校验失败" : msg;
    }
}
