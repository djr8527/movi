package ljl.bilibili.video.model.request;

import lombok.Data;

@Data
public class DeleteVideoInfoRequest {
    private int userId;
    private int videoId;
}
