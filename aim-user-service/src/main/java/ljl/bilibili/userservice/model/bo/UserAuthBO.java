package ljl.bilibili.userservice.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserAuthBO {
    private String uid;
    private String nickName;
    private String avatar;
    private String accessToken;
    private String refreshToken;
}
