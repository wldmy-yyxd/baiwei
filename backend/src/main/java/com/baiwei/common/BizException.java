package com.baiwei.common;

public class BizException extends RuntimeException {
    private final int code;
    private final transient Object data;

    public BizException(int code, String message) {
        super(message);
        this.code = code;
        this.data = null;
    }

    public BizException(int code, String message, Object data) {
        super(message);
        this.code = code;
        this.data = data;
    }

    public int getCode() {
        return code;
    }

    public Object getData() {
        return data;
    }

    public static BizException bad(String m) {
        return new BizException(400, m);
    }

    public static BizException unauthorized(String m) {
        return new BizException(401, m);
    }

    public static BizException forbidden() {
        return new BizException(403, "无权访问该资源");
    }

    public static BizException notFound(String m) {
        return new BizException(404, m);
    }

    public static BizException conflict(String m) {
        return new BizException(409, m);
    }
}
