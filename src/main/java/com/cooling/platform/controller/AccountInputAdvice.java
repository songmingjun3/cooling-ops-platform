package com.cooling.platform.controller;

import com.cooling.platform.common.response.Result;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Jackson parse errors may contain raw JSON or rejected credential values; never log or return them. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {AuthController.class, UsersController.class})
public class AccountInputAdvice {
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> unreadableBody() {
        return ResponseEntity.badRequest().body(Result.fail(400, "请求参数格式不正确，请检查 JSON 字段类型与枚举取值"));
    }
}
