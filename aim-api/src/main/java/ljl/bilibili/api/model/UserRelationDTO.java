package ljl.bilibili.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserRelationDTO {
    /**
     * 用户id
     */
    private Long userId;
    /**
     * 是否关注
     */
    private Boolean isFollow;
}
