package ljl.bilibili.gateway.filter;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import io.jsonwebtoken.Claims;
import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.gateway.properties.IgnoreUrlsProperties;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 认证过滤器
 **/
@Component
@Slf4j
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    @Resource
    private IgnoreUrlsProperties ignoreUrlsProperties;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();
    /**
     *打印请求路径，用自定义请求头隔绝csrf攻击，取出token认证用户与验证权限
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // todo 源网站校验
        String aigcBiliBiliHeader = exchange.getRequest().getHeaders().getFirst(AuthConstant.REQUEST_SAFE_HEADER);

        String path = exchange.getRequest().getURI().getPath();
        //跟踪请求路径
        if (!path.contains("webjars") && !path.contains("swagger") && !path.contains("doc.html")) {
            log.info(exchange.getRequest().getURI().getPath());
        }

        // 白名单校验
        ServerHttpRequest.Builder requestBuilder = exchange.getRequest().mutate();
        requestBuilder.header(AuthConstant.REQUEST_HEADER_GATEWAY_KEY, AuthConstant.REQUEST_HEADER_GATEWAY_SECRET); // 统一加暗号
        List<String> whiteList = ignoreUrlsProperties.getWhiteListUrls();
        if(whiteList!=null && !whiteList.isEmpty()){
            for (String pattern : whiteList) {
                if(pathMatcher.match(pattern,path)){
                    ServerHttpRequest request = requestBuilder.build();
                    return chain.filter(exchange.mutate().request(request).build());
                }
            }
        }
        boolean adminPath = pathMatcher.match("/api/v1/admin/**", path);
        // token解析：admin 路径优先读取 admin 短 token，兼容旧 header 回退
        String token = adminPath
                ? exchange.getRequest().getHeaders().getFirst(AuthConstant.JWT_ADMIN_SHORT_TOKEN_HEADER)
                : exchange.getRequest().getHeaders().getFirst(AuthConstant.JWT_SHORT_TOKEN_HEADER);
        if (adminPath && StrUtil.isBlank(token)) {
            token = exchange.getRequest().getHeaders().getFirst(AuthConstant.JWT_SHORT_TOKEN_HEADER);
        }

        if(StrUtil.isBlank(token) || !JwtUtil.validateToken(token)){
            return buildErrorResponse(exchange, "身份认证失败，token失效或为空");
        }

        if(Boolean.TRUE.equals(stringRedisTemplate.hasKey(AuthConstant.JWT_SHORT_TOKEN_BLACKLIST_PREFIX+token))){
            return buildErrorResponse(exchange, "身份已失效，请重新登录");
        }
        try {
            Claims claims = JwtUtil.getClaimsFromToken(token);
            String role = claims.get(AuthConstant.JWT_USER_ROLE, String.class);
            String uid = claims.get(AuthConstant.JWT_USER_IDENTITY, String.class);
            long userId = IdUtil.decode(uid);//解析用户id

            // 管理员路径校验
            if (adminPath) {
                if (!"ROLE_ADMIN".equals(role)) {
                    return buildForbiddenResponse(exchange, "权限不足，需要管理员权限");
                }
            }

            if(StrUtil.isBlank(uid)){
                return buildErrorResponse(exchange,"身份认证失败，token数据异常");
            }

            // 身份有效
            ServerHttpRequest newRequest = exchange.getRequest()
                    .mutate()
                    .header(AuthConstant.REQUEST_HEADER_USER_IDENTITY, Long.toString(userId))
                    .header(AuthConstant.REQUEST_HEADER_USER_ROLE, role)
                    .header(AuthConstant.REQUEST_HEADER_GATEWAY_KEY,AuthConstant.REQUEST_HEADER_GATEWAY_SECRET)
                    .build();

            return chain.filter(exchange.mutate().request(newRequest).build());
        } catch (Exception e) {
            log.error("Token解析异常: path={}, token={}, error={}", path, token, e.getMessage());
            return buildErrorResponse(exchange,"token解析失败");
        }

    }

    @Override
    public int getOrder() {
        return -1;
    }

    private Mono<Void> buildForbiddenResponse(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().add("Content-Type", "application/json;charset=UTF-8");
        Map<String,String> map = new HashMap<>();
        map.put("code","403");
        map.put("msg",message);
        map.put("data",null);
        byte[] bytes = JSONUtil.toJsonStr(map).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    private Mono<Void> buildErrorResponse(ServerWebExchange exchange,String message){
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().add("Content-Type", "application/json;charset=UTF-8");
        Map<String,String> map = new HashMap<>();
        map.put("code","401");
        map.put("msg",message);
        map.put("data",null);

        byte[] bytes = JSONUtil.toJsonStr(map).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);

        return response.writeWith(Mono.just(buffer));
    }
}

