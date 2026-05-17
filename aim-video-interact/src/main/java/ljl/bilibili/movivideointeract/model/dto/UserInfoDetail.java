package ljl.bilibili.movivideointeract.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserInfoDetail implements Serializable {
    @JsonIgnore
    private Long userId;
    private String uid;
    private String nickName;
    private String avatar;
    private String intro;
}
