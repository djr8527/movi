package ljl.bilibili.movivideointeract.model.response.videopage;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthorInfoResponse {
    private String authorUid;
    private String nickName;
    private String avatar;
}
