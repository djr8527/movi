package ljl.bilibili.util;

import io.jsonwebtoken.*;
import ljl.bilibili.enums.roles.AuthRole;
import ljl.bilibili.properties.JwtProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;

import static ljl.bilibili.constant.AuthConstant.*;

@Slf4j
@Component
public class JwtUtil {

    // 2. 定义一个静态变量来接收配置
    private static JwtProperties jwtProperties;

    /**
     * 3. 关键步骤：使用 Setter 注入
     * Spring 初始化该 Bean 时会调用此方法，我们将注入的实例赋值给静态变量
     */
    @Resource
    public void setJwtProperties(JwtProperties jwtProperties) {
        JwtUtil.jwtProperties = jwtProperties;
    }

    /**
     * 生成短jwt令牌 (改为 static)
     */
    public static String generateShortToken(Long userId, AuthRole role) {
        return generateToken(userId, jwtProperties.getShort_token_expiration(), role);
    }

    /**
     * 生成长jwt令牌 (改为 static)
     */
    public static String generateLongToken(Long userId, AuthRole role) {
        return generateToken(userId, jwtProperties.getLong_token_expiration(), role);
    }

    /**
     * 生成jwt令牌 (改为 static)
     */
    private static String generateToken(Long userId, long expirationTime, AuthRole role) {
        Map<String, Object> claims = new HashMap<>(2); // 建议设为2，避免扩容
        claims.put(JWT_USER_ROLE, role.getCode());
        String uid = IdUtil.encode(userId);
        claims.put(JWT_USER_IDENTITY, uid);
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(JWT_TOKEN_SUBJECT)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + expirationTime))
                .signWith(SignatureAlgorithm.HS512, jwtProperties.getSecretKey()) // 使用静态变量
                .compact();
    }

    /**
     * 解析 Token (改为 static)
     */
    public static Claims getClaimsFromToken(String token) {
        return Jwts.parser()
                .setSigningKey(jwtProperties.getSecretKey())
                .parseClaimsJws(token)
                .getBody();
    }

    /**
     * 校验jwt令牌是否合法 (改为 static)
     */
    public static boolean validateToken(String token) {
        try {
            Jwts.parser().setSigningKey(jwtProperties.getSecretKey()).parseClaimsJws(token);
            return true;
        } catch (ExpiredJwtException e) {
            log.info("Token已过期");
            return false;
        } catch (SignatureException e) {
            log.info("Token签名错误");
            return false;
        } catch (Exception e) { // 捕获其他 JwtException
            log.info("Token无效");
            return false;
        }
    }

    /**
     * 刷新token (改为 static)
     */
    public static String refreshToken(String longToken, Integer type) {
        if (validateToken(longToken)) {
            Claims claims = getClaimsFromToken(longToken);
            String uid = claims.get(JWT_USER_IDENTITY, String.class);
            Long userId = IdUtil.decode(uid);

            String roleCode = claims.get(JWT_USER_ROLE, String.class);
            AuthRole role = AuthRole.getByCode(roleCode);
            if (role == null) {
                throw new JwtException("Token中的角色无效");
            }

            if (type == 0) {
                return generateShortToken(userId, role);
            } else {
                return generateLongToken(userId, role);
            }
        } else {
            throw new JwtException("Invalid long token");
        }
    }
}

