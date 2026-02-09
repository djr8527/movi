package ljl.bilibili.enums.roles;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum AuthRole {
    USER("ROLE_USER", "普通用户"),
    ADMIN("ROLE_ADMIN", "系统管理员"),
    BANNED("ROLE_BANNED", "被封禁用户");

    @JsonValue
    @EnumValue
    private final String code;
    private final String desc;

    /**
     *  ✅ 新增：静态查找方法
     * 作用：把 "ROLE_USER" 变回 AuthRole.USER
     */
    public static AuthRole getByCode(String code) {
        if (code == null) {
            return null;
        }
        for (AuthRole role : values()) {
            if (role.getCode().equals(code)) {
                return role;
            }
        }
        // 如果找不到，可以返回 null 或者默认给 USER，看业务需求
        return null;
    }
}
