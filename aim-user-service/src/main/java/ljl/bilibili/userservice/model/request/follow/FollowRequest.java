package ljl.bilibili.userservice.model.request.follow;
import ljl.bilibili.userservice.entity.Follow;
import lombok.Data;
import org.springframework.beans.BeanUtils;

@Data
public class FollowRequest {
    int fansId;
    int idolId;
    public Follow toEntity(){
        Follow follow=new Follow();
        BeanUtils.copyProperties(this,follow);
        return follow;
    }
}
