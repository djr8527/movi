package ljl.bilibili.constant;

public class AuthConstant {
    public static final String JWT_USER_ROLE ="role";
    public static final String JWT_USER_IDENTITY ="uid";
    public static final String JWT_TOKEN_SUBJECT ="bilibili";

    public static final String JWT_SHORT_TOKEN_HEADER="shortAuthorization";
    public static final String JWT_LONG_TOKEN_HEADER="longAuthorization";
    public static final String JWT_ADMIN_SHORT_TOKEN_HEADER="adminShortAuthorization";
    public static final String JWT_ADMIN_LONG_TOKEN_HEADER="adminLongAuthorization";
    public static final String JWT_SHORT_TOKEN_BLACKLIST_PREFIX = "userservice:blacklist:short_token:";

    public static final String REQUEST_HEADER_USER_IDENTITY = "X-User-Id";
    public static final String REQUEST_HEADER_USER_ROLE = "X-User-Role";

    public static final String REQUEST_SAFE_HEADER ="aimovi";

    public static final String REQUEST_HEADER_GATEWAY_KEY = "aimovi-header";
    public static final String REQUEST_HEADER_GATEWAY_SECRET = "X-innner-aimovi-header-2025";
}
