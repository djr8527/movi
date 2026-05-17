package ljl.bilibili.userservice.model.request.self_center;

import ljl.bilibili.userservice.entity.Privilege;
import lombok.Data;
import org.springframework.beans.BeanUtils;

/**
 * 更新权限设置请求：0/1 控制各维度是否可见。前端传全字段，用户 ID 由后端从 UserContext 取。
 */
@Data
public class EditUserCenterPrivilegeRequest {

    private Integer collectGroup;
    private Integer remotelyLike;
    private Integer fansList;
    private Integer idolList;
    private Integer videoSubmission;

    /**
     * 转为实体（全字段），userId 由 Service 从 UserContext 传入。
     */
    public Privilege toEntity(Long userId) {
        Privilege privilege = new Privilege();
        privilege.setUserId(userId);
        BeanUtils.copyProperties(this, privilege);
        return privilege;
    }
}
