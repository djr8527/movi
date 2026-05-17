package ljl.bilibili.userservice.model.request.self_center;

import ljl.bilibili.userservice.constant.AuthConstant;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@Data
public class EditUserInfoRequest {
    private Integer id;
    private String nickname;
    private MultipartFile coverImg;
    private String intro;
    // public User toEntity(){
    //     User user =new User();
    //     BeanUtils.copyProperties(this, user);
    //     return user;
    // }
    public Map<String,Object> toMap(){
        Map<String,Object> map=new HashMap<>();
        map.put(AuthConstant.TABLE_NAME, AuthConstant.USER_TABLE_NAME);
        map.put(AuthConstant.OPERATION_TYPE, AuthConstant.OPERATION_TYPE_UPDATE);
        map.put(AuthConstant.TABLE_ID,id);
        if(nickname!=null){
            map.put(AuthConstant.USER_NICKNAME,nickname);
        }
        if(intro!=null){
            map.put(AuthConstant.USER_INTRO,intro);
        }
        return map;
    }
}
